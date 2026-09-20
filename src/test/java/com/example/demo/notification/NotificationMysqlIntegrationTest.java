package com.example.demo.notification;

import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 역할: 분리된 로컬 MySQL에서 실제 스키마·JPA·동시 실행권·실패 복구 SQL을 검증한다. */
@Tag("external")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NotificationMysqlIntegrationTest {
    private JdbcTemplate jdbc;
    private LocalContainerEntityManagerFactoryBean factory;
    private SubmissionNotificationJobRepository jobs;
    private NotificationJobExecutionService executions;
    private JpaTransactionManager manager;

    @BeforeAll
    void initialize() throws Exception {
        // 기존 DB 주소를 인자로 받지 않는다. 전용 컨테이너/스키마로 고정한다.
        var dataSource = new DriverManagerDataSource(
                "jdbc:mysql://127.0.0.1:3308/notification_verify?allowPublicKeyRetrieval=true&useSSL=false", "root", "");
        jdbc = new JdbcTemplate(dataSource);
        try (var connection = dataSource.getConnection()) {
            // 첫 실행만 스키마 생성. 재실행에서는 동일 테이블을 유지하고 테스트 행만 정리한다.
            if (!connection.getMetaData().getTables("notification_verify", null,
                    "submission_notification_job", null).next()) {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V16__add_submission_notification_job.sql"));
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V17__add_notification_execution_lease.sql"));
            }
        }
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("com.example.demo.notification");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
        factory.afterPropertiesSet();
        manager = new JpaTransactionManager(factory.getObject());
        jobs = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()))
                .getRepository(SubmissionNotificationJobRepository.class);
        executions = new NotificationJobExecutionService(jobs, manager);
    }

    @BeforeEach
    void resetOnlyVerificationRows() { jdbc.update("DELETE FROM notification_verify.submission_notification_job"); }

    @AfterAll
    void close() {
        if (factory != null) {
            jdbc.update("DELETE FROM notification_verify.submission_notification_job");
            factory.destroy();
        }
    }

    private LocalDateTime now() {
        return jdbc.queryForObject("SELECT TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6))", LocalDateTime.class);
    }

    private long insert(int minutesAgo) {
        var end = now().minusMinutes(minutesAgo);
        return new TransactionTemplate(manager).execute(tx ->
                jobs.saveAndFlush(SubmissionNotificationJob.pending(end.minusDays(1), end)).getId());
    }

    @Test
    void realQueueAndDatabaseProcessFakeSuccessFailureRetryAndEmpty() throws Exception {
        String queue = "integration.handler." + java.util.UUID.randomUUID();
        var submissions = mock(com.example.demo.place.repository.PlaceSubmissionRepository.class);
        when(submissions.countBySubmitterTypeAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                any(), any(), any(), any())).thenReturn(3L);
        var sender = new FakeNotificationSender();
        var handler = new NotificationJobHandler(executions, jobs, submissions, sender, manager, 60);
        var handled = new java.util.concurrent.atomic.AtomicInteger();
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("test", Map.of(
                    "app.notification.messaging-enabled", "true", "app.notification.consumer-enabled", "true",
                    "app.notification.consumer-auto-startup", "false", "app.notification.queue", queue,
                    "RABBITMQ_HOST", "127.0.0.1")));
            context.registerBean(NotificationJobConsumer.Handler.class, () -> id -> {
                handler.handle(id);
                handled.incrementAndGet();
            });
            context.register(NotificationMessagingConfig.class, NotificationConsumerConfig.class);
            context.refresh();
            var listener = context.getBean(org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer.class);
            var publisher = context.getBean(NotificationJobPublisher.class);
            var admin = context.getBean(org.springframework.amqp.rabbit.core.RabbitAdmin.class);
            try {
                long success = insert(1);
                publisher.publish(success);
                publisher.publish(success);
                listener.start();
                awaitHandled(handled, 2);
                assertEquals(1, sender.received().size());
                assertEquals(SubmissionNotificationJob.Status.SUCCEEDED, jobs.findById(success).orElseThrow().getStatus());
                assertEquals(1, jobs.findById(success).orElseThrow().getAttemptCount());

                sender.succeed(false);
                long retry = insert(2);
                publisher.publish(retry);
                awaitHandled(handled, 3);
                assertEquals(SubmissionNotificationJob.Status.RETRY_WAIT, jobs.findById(retry).orElseThrow().getStatus());
                sender.succeed(true);
                jdbc.update("UPDATE submission_notification_job SET next_attempt_at=TIMESTAMPADD(SECOND,-1,TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))) WHERE id=?", retry);
                assertEquals(1, new NotificationJobRepublishService(jobs, publisher, manager).republishDue(20).confirmed());
                awaitHandled(handled, 4);
                assertEquals(SubmissionNotificationJob.Status.SUCCEEDED, jobs.findById(retry).orElseThrow().getStatus());
                assertEquals(2, jobs.findById(retry).orElseThrow().getAttemptCount());

                when(submissions.countBySubmitterTypeAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                        any(), any(), any(), any())).thenReturn(0L);
                long empty = insert(3);
                publisher.publish(empty);
                awaitHandled(handled, 5);
                assertEquals(SubmissionNotificationJob.Status.EMPTY, jobs.findById(empty).orElseThrow().getStatus());
                assertEquals(3, sender.received().size());
                listener.stop();
                assertNull(context.getBean(org.springframework.amqp.rabbit.core.RabbitTemplate.class).receive(queue));
            } finally {
                listener.stop();
                admin.deleteQueue(queue);
            }
        }
    }

    private void awaitHandled(java.util.concurrent.atomic.AtomicInteger handled, int expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (handled.get() < expected && System.nanoTime() < deadline) Thread.sleep(20);
        assertEquals(expected, handled.get());
    }

    @Test
    void concurrentConsumersHaveExactlyOneWinner() throws Exception {
        long id = insert(1);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> contender = () -> { start.await(); return executions.tryAcquire(id).isPresent(); };
            var first = pool.submit(contender);
            var second = pool.submit(contender);
            start.countDown();
            assertNotEquals(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
        assertEquals(SubmissionNotificationJob.Status.PROCESSING, jobs.findById(id).orElseThrow().getStatus());
    }

    @Test
    void expiredLeaseIsRepublishedAndOldOwnerCannotWrite() {
        long id = insert(1);
        var old = executions.tryAcquire(id).orElseThrow();
        jdbc.update("UPDATE submission_notification_job SET lease_until = TIMESTAMPADD(SECOND,-1,TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))) WHERE id=?", id);
        var publisher = mock(NotificationJobPublisher.class);
        var result = new NotificationJobRepublishService(jobs, publisher, manager).republishDue(20);
        assertEquals(1, result.confirmed());
        verify(publisher).publish(id);
        var current = executions.tryAcquire(id).orElseThrow();
        assertNotEquals(old.token(), current.token());
        assertFalse(executions.complete(old, SubmissionNotificationJob.Status.SUCCEEDED));
        assertFalse(executions.fail(old, 30));
        assertTrue(executions.complete(current, SubmissionNotificationJob.Status.SUCCEEDED));
        assertTrue(executions.tryAcquire(id).isEmpty());
        assertNull(jobs.findById(id).orElseThrow().getExecutionToken());
    }

    @Test
    void failureReleasesLeaseAndDueRetryIsPublished() {
        long id = insert(1);
        var owner = executions.tryAcquire(id).orElseThrow();
        assertTrue(executions.fail(owner, 60));
        var saved = jobs.findById(id).orElseThrow();
        assertEquals(SubmissionNotificationJob.Status.RETRY_WAIT, saved.getStatus());
        assertNull(saved.getExecutionToken());
        assertNull(saved.getLeaseUntil());
        assertTrue(executions.tryAcquire(id).isEmpty());
        var time = now();
        assertTrue(jobs.findRepublishCandidates(time, time.minusMinutes(10), PageRequest.of(0, 20)).isEmpty());
        jdbc.update("UPDATE submission_notification_job SET next_attempt_at=TIMESTAMPADD(SECOND,-1,TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))) WHERE id=?", id);
        var publisher = mock(NotificationJobPublisher.class);
        assertEquals(1, new NotificationJobRepublishService(jobs, publisher, manager).republishDue(20).confirmed());
        verify(publisher).publish(id);
        assertTrue(executions.tryAcquire(id).isPresent());
    }

    @Test
    void retryBeyondDeadlineBecomesFailedAndOverdueLeaseIsExcluded() {
        long id = insert(9);
        assertTrue(executions.fail(executions.tryAcquire(id).orElseThrow(), 120));
        assertEquals(SubmissionNotificationJob.Status.FAILED, jobs.findById(id).orElseThrow().getStatus());
        assertNull(jobs.findById(id).orElseThrow().getNextAttemptAt());
        long other = insert(2);
        executions.tryAcquire(other).orElseThrow();
        jdbc.update("UPDATE submission_notification_job SET window_end=TIMESTAMPADD(MINUTE,-11,TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))), lease_until=TIMESTAMPADD(SECOND,-1,TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))) WHERE id=?", other);
        assertTrue(executions.tryAcquire(other).isEmpty());
        var time = now();
        assertTrue(jobs.findRepublishCandidates(time, time.minusMinutes(10), PageRequest.of(0, 20)).isEmpty());
    }

    @Test
    void publishFailureLeavesRealCommittedPendingRow() {
        var publisher = mock(NotificationJobPublisher.class);
        doThrow(new com.example.demo.common.exception.BusinessException(
                com.example.demo.common.exception.ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE)).when(publisher).publish(anyLong());
        var end = now().minusMinutes(1);
        var dispatcher = new NotificationJobDispatchService(jobs, publisher, manager);
        assertThrows(com.example.demo.common.exception.BusinessException.class,
                () -> dispatcher.createAndPublish(end.minusDays(1), end));
        assertEquals(SubmissionNotificationJob.Status.PENDING, jobs.findByWindowEnd(end).orElseThrow().getStatus());
    }
}
