package com.example.demo.notification;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** 역할: 실제 Slack 없이 로그 선택·중복 억제·비동기 격리·비밀값 제거를 검증한다. */
class ErrorLogSlackAppenderTest {
    private final LoggerContext context = new LoggerContext();
    private final LinkedBlockingQueue<String> messages = new LinkedBlockingQueue<>();
    private final AtomicLong clock = new AtomicLong();
    private ErrorLogSlackAppender appender;

    @AfterEach
    void close() {
        if (appender != null) appender.stop();
        context.stop();
    }

    private void start(Consumer<String> sender, int capacity) {
        appender = new ErrorLogSlackAppender(sender, "test", List.of("private-value-123"), clock::get, capacity);
        appender.setContext(context);
        appender.start();
    }

    private LoggingEvent event(Level level, String logger, String message, Throwable error, Object... args) {
        var event = new LoggingEvent(getClass().getName(), context.getLogger(logger), level, message, error, args);
        event.setThreadName("test-request");
        return event;
    }

    private void error(String message) {
        appender.doAppend(event(Level.ERROR, "app.scheduler", message, null));
    }

    @Test
    void onlyErrorsIncludingFrameworkLoggersReachSlack() throws Exception {
        start(messages::add, 32);
        appender.doAppend(event(Level.WARN, "app", "warning", null));
        appender.doAppend(event(Level.INFO, "app", "info", null));
        appender.doAppend(event(Level.ERROR, "org.springframework.amqp.Listener", "consumer failed", null));
        assertTrue(messages.poll(2, TimeUnit.SECONDS).contains("consumer failed"));
        assertNull(messages.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test
    void argumentsDoNotBreakDeduplicationAndCooldownExpires() throws Exception {
        start(messages::add, 32);
        for (int i = 0; i < 100; i++) appender.doAppend(event(Level.ERROR, "app", "job {} failed", null, i));
        assertTrue(messages.poll(2, TimeUnit.SECONDS).contains("job 0 failed"));
        assertNull(messages.poll(100, TimeUnit.MILLISECONDS));
        clock.addAndGet(TimeUnit.MINUTES.toNanos(5));
        appender.doAppend(event(Level.ERROR, "app", "job {} failed", null, 101));
        assertTrue(messages.poll(2, TimeUnit.SECONDS).contains("101"));
    }

    @Test
    void simultaneousErrorsAreSentOnce() throws Exception {
        start(messages::add, 32);
        try (var threads = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 100; i++) threads.submit(() -> error("same failure"));
        }
        assertNotNull(messages.poll(2, TimeUnit.SECONDS));
        assertNull(messages.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test
    void distinctCausesHaveSeparateAlertsAndIncludeFrames() throws Exception {
        start(messages::add, 32);
        appender.doAppend(event(Level.ERROR, "app", "failed", new IllegalStateException("db failed")));
        appender.doAppend(event(Level.ERROR, "app", "failed", new IllegalArgumentException("invalid")));
        String first = messages.poll(2, TimeUnit.SECONDS);
        String second = messages.poll(2, TimeUnit.SECONDS);
        assertTrue(first.contains("IllegalStateException"));
        assertTrue(first.contains("at "));
        assertTrue(second.contains("IllegalArgumentException"));
    }

    @Test
    void masksConfiguredSecretsUrlsCredentialsAndEmail() throws Exception {
        start(messages::add, 32);
        error("private-value-123 https://hooks.slack.com/services/AAA/BBB/CCC\npassword=hidden\nuser@example.com");
        String sent = messages.poll(2, TimeUnit.SECONDS);
        assertFalse(sent.contains("private-value-123"));
        assertFalse(sent.contains("AAA/BBB"));
        assertFalse(sent.contains("hidden"));
        assertFalse(sent.contains("user@example.com"));
        assertTrue(sent.contains("REDACTED"));
    }

    @Test
    void boundsPayloadAndIncludesNestedCause() throws Exception {
        start(messages::add, 32);
        var cause = new IllegalStateException("nested private-value-123");
        appender.doAppend(event(Level.ERROR, "app", "x".repeat(10000), new RuntimeException("outer", cause)));
        String sent = messages.poll(2, TimeUnit.SECONDS);
        assertTrue(sent.length() <= 3000);
        assertTrue(sent.contains("Caused by:"));
        assertFalse(sent.contains("private-value-123"));
    }

    @Test
    void slowSenderAndFullQueueNeverRunOnCaller() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        start(message -> {
            assertEquals("error-slack-worker", Thread.currentThread().getName());
            entered.countDown();
            try { release.await(3, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            messages.add(message);
        }, 1);
        try {
            error("first");
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertTimeoutPreemptively(java.time.Duration.ofSeconds(1), () -> {
                error("second");
                error("dropped");
            });
            release.countDown();
            assertNotNull(messages.poll(2, TimeUnit.SECONDS));
            assertNotNull(messages.poll(2, TimeUnit.SECONDS));
            assertNull(messages.poll(100, TimeUnit.MILLISECONDS));
            error("dropped"); // 큐가 거절한 오류는 중복 억제에 등록하지 않아 다음 발생 시 재시도할 수 있다.
            assertTrue(messages.poll(2, TimeUnit.SECONDS).contains("dropped"));
        } finally { release.countDown(); }
    }

    @Test
    void senderFailureIsIsolatedAndNextDifferentErrorStillRuns() throws Exception {
        start(message -> {
            messages.add(message);
            throw new IllegalStateException("secret URL");
        }, 32);
        assertDoesNotThrow(() -> error("first"));
        error("first");
        error("second");
        assertNotNull(messages.poll(2, TimeUnit.SECONDS));
        assertNotNull(messages.poll(2, TimeUnit.SECONDS));
        assertNull(messages.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test
    void internalTransportErrorsAndWorkerRecursionAreExcluded() throws Exception {
        start(message -> {
            error("recursive");
            messages.add(message);
        }, 32);
        appender.doAppend(event(Level.ERROR, ErrorLogSlackConfig.class.getName(), "internal", null));
        appender.doAppend(event(Level.ERROR, "jdk.internal.net.http.HttpClient", "transport", null));
        error("original");
        assertTrue(messages.poll(2, TimeUnit.SECONDS).contains("original"));
        assertNull(messages.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test
    void stopInterruptsSenderAndRejectsFurtherEvents() throws Exception {
        var entered = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        start(message -> {
            entered.countDown();
            try { new CountDownLatch(1).await(); }
            catch (InterruptedException e) { interrupted.countDown(); Thread.currentThread().interrupt(); }
        }, 32);
        error("waiting");
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        appender.stop();
        assertTrue(interrupted.await(2, TimeUnit.SECONDS));
        assertFalse(appender.isStarted());
        assertDoesNotThrow(() -> error("after stop"));
    }

    @Test
    void businessServerErrorsAreErrorButClientErrorsRemainWarnings() {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
                .getLogger(com.example.demo.common.exception.GlobalExceptionHandler.class);
        var captured = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        try {
            var handler = new com.example.demo.common.exception.GlobalExceptionHandler();
            var server = handler.handleBusiness(new com.example.demo.common.exception.BusinessException(
                    com.example.demo.common.exception.ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE));
            var client = handler.handleBusiness(new com.example.demo.common.exception.BusinessException(
                    com.example.demo.common.exception.ErrorCode.ROOM_NOT_FOUND));
            assertEquals(503, server.getStatusCode().value());
            assertEquals(404, client.getStatusCode().value());
            assertEquals(Level.ERROR, captured.list.get(0).getLevel());
            assertTrue(captured.list.get(0).getFormattedMessage().contains("HTTP 503 | NOTIFICATION_PUBLISH_UNAVAILABLE"));
            assertNotNull(captured.list.get(0).getThrowableProxy());
            assertEquals(Level.WARN, captured.list.get(1).getLevel());
            handler.handleUnexpected(new IllegalStateException("unexpected"));
            assertTrue(captured.list.get(2).getFormattedMessage().contains("HTTP 500 | INTERNAL_ERROR"));
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }
}
