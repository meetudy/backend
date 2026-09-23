package com.example.demo.notification;

import com.example.demo.place.entity.*;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** 역할: 전용 DB에 실제 Flyway 이력을 적용하여 익명 제보 집계와 최초 활성화 보존을 검증한다. */
@Tag("external")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NotificationSubmissionMysqlIntegrationTest {
    private JdbcTemplate jdbc;
    private LocalContainerEntityManagerFactoryBean factory;
    private PlaceSubmissionRepository submissions;
    private JpaTransactionManager manager;
    private final List<Long> inserted = new ArrayList<>();
    private final LocalDateTime end = LocalDateTime.of(2030, 1, 1, 20, 0);
    private final LocalDateTime start = end.minusHours(5);

    @BeforeAll void setup() {
        var admin = new JdbcTemplate(new DriverManagerDataSource("jdbc:mysql://127.0.0.1:3308/?allowPublicKeyRetrieval=true&useSSL=false", "root", ""));
        admin.execute("CREATE DATABASE IF NOT EXISTS notification_submission_verify CHARACTER SET utf8mb4");
        var ds = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:3308/notification_submission_verify?allowPublicKeyRetrieval=true&useSSL=false", "root", "");
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        jdbc = new JdbcTemplate(ds);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(ds);
        factory.setPackagesToScan("com.example.demo");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        // Boot 없이 생성하므로 실제 서버의 camelCase → snake_case 명명 규칙을 명시한다.
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate",
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl"));
        factory.afterPropertiesSet();
        manager = new JpaTransactionManager(factory.getObject());
        submissions = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject())).getRepository(PlaceSubmissionRepository.class);
    }

    @AfterEach void cleanup() {
        for (long id : inserted) jdbc.update("UPDATE place_submission SET notification_job_id=NULL WHERE id=?", id);
        for (long id : inserted) jdbc.update("DELETE FROM place_submission WHERE id=?", id);
        inserted.clear();
        jdbc.update("DELETE FROM submission_notification_activation WHERE id=1");
    }
    @AfterAll void close() { if (factory != null) factory.destroy(); }

    private long add(LocalDateTime created, SubmitterType type, ReviewStatus status) {
        var item = PlaceSubmission.anonymous("집계 검증", "검증 주소")
                .facilities(ReportedPowerLevel.FEW, null, null, null, null).build();
        org.springframework.test.util.ReflectionTestUtils.setField(item, "createdAt", created);
        org.springframework.test.util.ReflectionTestUtils.setField(item, "submitterType", type);
        if (type == SubmitterType.SYSTEM) {
            org.springframework.test.util.ReflectionTestUtils.setField(item, "sourceType", EvidenceSourceType.OTHER);
            org.springframework.test.util.ReflectionTestUtils.setField(item, "evidenceReference", "integration");
        }
        long id = new TransactionTemplate(manager).execute(tx -> submissions.saveAndFlush(item).getId());
        inserted.add(id);
        if (status != ReviewStatus.PENDING) review(id, status);
        return id;
    }

    private void review(long id, ReviewStatus status) {
        // 전용 DB의 Flyway 시드 검토자/장소를 참조하고 정상 검토 상태 제약을 유지한다.
        jdbc.update("""
                UPDATE place_submission SET submission_status=?,
                    reviewed_by_admin_id=(SELECT MIN(id) FROM admin), reviewed_at=NOW(),
                    resolved_curated_place_id=?, rejection_reason=? WHERE id=?
                """, status.name(), status == ReviewStatus.APPROVED
                ? jdbc.queryForObject("SELECT MIN(id) FROM curated_place", Long.class) : null,
                status == ReviewStatus.REJECTED ? "검증 반려 사유" : null, id);
    }

    private long count() {
        return submissions.countBySubmitterTypeAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                SubmitterType.ANONYMOUS, ReviewStatus.PENDING, start, end);
    }

    @Test void reproducesLateCommitMissingFromNextTimeWindow() throws Exception {
        // 서로 다른 DB 연결: 한쪽의 저장은 미커밋 상태로 두고 다른 쪽에서 집계한다.
        try (var writer = Objects.requireNonNull(jdbc.getDataSource()).getConnection()) {
            writer.setAutoCommit(false);
            try {
                try (var statement = writer.prepareStatement("""
                        INSERT INTO place_submission(submitted_name, submitted_road_address,
                            power_level, submitter_type, submission_status, created_at)
                        VALUES ('늦은 커밋 검증', '검증 주소', 'FEW', 'ANONYMOUS', 'PENDING', ?)
                        """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
                    statement.setTimestamp(1, java.sql.Timestamp.valueOf(end.minusSeconds(1)));
                    statement.executeUpdate();
                    try (var keys = statement.getGeneratedKeys()) {
                        assertTrue(keys.next());
                        inserted.add(keys.getLong(1));
                    }
                }
                assertEquals(0, count(), "집계 시점에는 미커밋 제보가 보이지 않는다");
                writer.commit();
                assertEquals(1, count(), "늦게 커밋된 제보는 이미 종료한 범위에 속한다");
                assertEquals(0, submissions.countBySubmitterTypeAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                        SubmitterType.ANONYMOUS, ReviewStatus.PENDING, end, end.plusDays(1)),
                        "다음 날 시작점을 전진시키면 이 제보는 다시 집계되지 않는다");
                assertEquals(inserted, submissions.findUnnotifiedSubmissionIds(start, end.plusDays(1)),
                        "새 집계는 활성화 이후 미통지 ID를 찾으므로 늦은 커밋도 포함한다");
            } finally { writer.rollback(); }
        }
    }

    @Test void preservesFractionalCreationTimeAfterMigration() {
        var original = start.plusNanos(123_456_000);
        long id = add(original, SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        var stored = jdbc.queryForObject("SELECT created_at FROM place_submission WHERE id=?", LocalDateTime.class, id);
        assertEquals(original, stored);
        assertTrue(submissions.findUnnotifiedSubmissionIds(original.plusNanos(1000), end).isEmpty());
        assertEquals(java.util.List.of(id), submissions.findUnnotifiedSubmissionIds(original, end));
    }

    @Test void actualQueryIncludesStartExcludesEndAndFiltersReviewAndSubmitter() {
        add(start.minusSeconds(1), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        add(start, SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        long inside = add(end.minusSeconds(1), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        add(end, SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        add(end.plusSeconds(1), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        for (var type : List.of(SubmitterType.GDG, SubmitterType.ADMIN, SubmitterType.SYSTEM)) add(start, type, ReviewStatus.PENDING);
        add(start, SubmitterType.ANONYMOUS, ReviewStatus.APPROVED);
        add(start, SubmitterType.ANONYMOUS, ReviewStatus.REJECTED);
        assertEquals(2, count());
        review(inside, ReviewStatus.APPROVED);
        assertEquals(1, count());
    }

    @Test void activationIsExplicitAndPreservedAcrossNewServiceInstances() {
        var firstService = new NotificationActivationService(jdbc, manager);
        assertTrue(firstService.dueWindow().isEmpty());
        var first = firstService.activateOnce();
        var restarted = new NotificationActivationService(jdbc, manager);
        assertEquals(first, restarted.activateOnce());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM submission_notification_activation", Integer.class));
    }

    @Test void realSubmissionCountReachesFakeSenderThroughHandler() {
        var now = jdbc.queryForObject("SELECT TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))", LocalDateTime.class);
        var finish = now.minusMinutes(1).withNano(0);
        var begin = finish.minusHours(1);
        jdbc.update("INSERT INTO submission_notification_activation VALUES(1,?)", begin);
        add(begin, SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        add(finish.minusSeconds(1), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        add(finish, SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        var jobs = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()))
                .getRepository(SubmissionNotificationJobRepository.class);
        long id = new TransactionTemplate(manager).execute(tx -> jobs.saveAndFlush(SubmissionNotificationJob.pending(begin, finish)).getId());
        try {
            var sender = new FakeNotificationSender();
            new NotificationJobHandler(new NotificationJobExecutionService(jobs, manager), jobs, submissions,
                    summary -> {
                        sender.send(summary);
                        // 집계 후 전송 중 새로 커밋된 제보를 성공 목록에 섞어 기록하면 안 된다.
                        add(begin.plusMinutes(10), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
                        return true;
                    }, manager, 60).handle(id);
            assertEquals(2, sender.received().getFirst().count());
            assertEquals(SubmissionNotificationJob.Status.SUCCEEDED, jobs.findById(id).orElseThrow().getStatus());
            assertEquals(2, submissions.findUnnotifiedSubmissionIds(begin, finish.plusSeconds(1)).size(), "종료 경계와 전송 도중 커밋된 제보는 미통지로 남는다");
        } finally {
            jdbc.update("UPDATE place_submission SET notification_job_id=NULL WHERE notification_job_id=?", id);
            jdbc.update("DELETE FROM submission_notification_job WHERE id=?", id);
        }
    }

    @Test void scheduleIncludesYesterdayUnnotifiedSubmissionAndCompletesWithFakeSender() {
        var now = jdbc.queryForObject("SELECT TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))", LocalDateTime.class);
        var finish = now.minusMinutes(1);
        var activated = finish.minusDays(2);
        jdbc.update("INSERT INTO submission_notification_activation VALUES(1,?)", activated);
        long oldSubmission = add(finish.minusDays(1).minusMinutes(1), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        var jobs = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()))
                .getRepository(SubmissionNotificationJobRepository.class);
        long oldJob = new TransactionTemplate(manager).execute(tx -> jobs.saveAndFlush(
                SubmissionNotificationJob.pending(activated, finish.minusDays(1))).getId());
        jdbc.update("UPDATE submission_notification_job SET status='FAILED',next_attempt_at=NULL WHERE id=?", oldJob);
        var activation = org.mockito.Mockito.mock(NotificationActivationService.class);
        org.mockito.Mockito.when(activation.dueWindow()).thenReturn(java.util.Optional.of(
                new NotificationWindowPlanner.Window(activated, finish)));
        var sender = new FakeNotificationSender();
        var handler = new NotificationJobHandler(new NotificationJobExecutionService(jobs, manager),
                jobs, submissions, sender, manager, 120);
        var publisher = org.mockito.Mockito.mock(NotificationJobPublisher.class);
        org.mockito.Mockito.doAnswer(call -> { handler.handle(call.getArgument(0)); return null; })
                .when(publisher).publish(org.mockito.ArgumentMatchers.anyLong());
        try {
            var schedule = new NotificationSchedule(activation,
                    new NotificationJobDispatchService(jobs, publisher, manager),
                    new NotificationJobRepublishService(jobs, publisher, manager));
            schedule.tick();
            schedule.tick();
            assertEquals(1, sender.received().size());
            assertEquals(1, sender.received().getFirst().count());
            long newJob = jobs.findByWindowEnd(finish).orElseThrow().getId();
            assertEquals(newJob, jdbc.queryForObject("SELECT notification_job_id FROM place_submission WHERE id=?", Long.class, oldSubmission));
            assertEquals(SubmissionNotificationJob.Status.SUCCEEDED, jobs.findById(newJob).orElseThrow().getStatus());
        } finally {
            jdbc.update("UPDATE place_submission SET notification_job_id=NULL WHERE id=?", oldSubmission);
            jdbc.update("DELETE FROM submission_notification_job WHERE window_end=? OR id=?", finish, oldJob);
        }
    }

    @Test void alreadyNotifiedSubmissionCannotBeReassignedAndEntitySavePreservesMark() {
        var now = jdbc.queryForObject("SELECT TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))", LocalDateTime.class);
        long submission = add(now.minusMinutes(2), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        var jobs = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()))
                .getRepository(SubmissionNotificationJobRepository.class);
        long first = new TransactionTemplate(manager).execute(tx -> jobs.saveAndFlush(
                SubmissionNotificationJob.pending(now.minusHours(1), now.minusMinutes(1))).getId());
        long second = new TransactionTemplate(manager).execute(tx -> jobs.saveAndFlush(
                SubmissionNotificationJob.pending(now.minusHours(1), now.minusSeconds(30))).getId());
        try {
            var service = new NotificationJobExecutionService(jobs, manager);
            var owner = service.tryAcquire(first).orElseThrow();
            new TransactionTemplate(manager).executeWithoutResult(tx -> {
                var stale = submissions.findById(submission).orElseThrow();
                assertTrue(service.completeDelivered(owner, List.of(submission)));
                org.springframework.test.util.ReflectionTestUtils.setField(stale, "note", "review update");
                submissions.flush();
            });
            var nextOwner = service.tryAcquire(second).orElseThrow();
            assertThrows(com.example.demo.common.exception.BusinessException.class,
                    () -> service.completeDelivered(nextOwner, List.of(submission)));
            assertEquals(first, jdbc.queryForObject("SELECT notification_job_id FROM place_submission WHERE id=?", Long.class, submission));
            assertEquals(SubmissionNotificationJob.Status.PROCESSING, jobs.findById(second).orElseThrow().getStatus());
            assertFalse(submissions.findUnnotifiedSubmissionIds(now.minusHours(1), now).contains(submission));
        } finally {
            jdbc.update("UPDATE place_submission SET notification_job_id=NULL WHERE id=?", submission);
            jdbc.update("DELETE FROM submission_notification_job WHERE id IN (?,?)", first, second);
        }
    }

    @Test void missingSubmissionRollsBackJobCompletionAndEarlierMarks() {
        var now = jdbc.queryForObject("SELECT TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))", LocalDateTime.class);
        long submission = add(now.minusMinutes(2), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        var jobs = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()))
                .getRepository(SubmissionNotificationJobRepository.class);
        long job = new TransactionTemplate(manager).execute(tx -> jobs.saveAndFlush(
                SubmissionNotificationJob.pending(now.minusHours(1), now.minusMinutes(1))).getId());
        try {
            var service = new NotificationJobExecutionService(jobs, manager);
            var owner = service.tryAcquire(job).orElseThrow();
            // UPDATE 0건을 실패로 처리해야 앞서 성공한 제보 갱신도 롤백된다.
            assertThrows(com.example.demo.common.exception.BusinessException.class,
                    () -> service.completeDelivered(owner, List.of(submission, Long.MAX_VALUE)));
            assertEquals(SubmissionNotificationJob.Status.PROCESSING, jobs.findById(job).orElseThrow().getStatus());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM place_submission WHERE notification_job_id=?", Integer.class, job));
        } finally {
            jdbc.update("UPDATE place_submission SET notification_job_id=NULL WHERE notification_job_id=?", job);
            jdbc.update("DELETE FROM submission_notification_job WHERE id=?", job);
        }
    }
}
