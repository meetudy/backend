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
        add(begin, SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        add(finish.minusSeconds(1), SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        add(finish, SubmitterType.ANONYMOUS, ReviewStatus.PENDING);
        var jobs = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()))
                .getRepository(SubmissionNotificationJobRepository.class);
        long id = new TransactionTemplate(manager).execute(tx -> jobs.saveAndFlush(SubmissionNotificationJob.pending(begin, finish)).getId());
        try {
            var sender = new FakeNotificationSender();
            new NotificationJobHandler(new NotificationJobExecutionService(jobs, manager), jobs, submissions,
                    sender, manager, 60).handle(id);
            assertEquals(2, sender.received().getFirst().count());
            assertEquals(SubmissionNotificationJob.Status.SUCCEEDED, jobs.findById(id).orElseThrow().getStatus());
        } finally { jdbc.update("DELETE FROM submission_notification_job WHERE id=?", id); }
    }
}
