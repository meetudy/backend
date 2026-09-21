package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** 역할: 실제 Slack 대신 로컬 HTTP 서버로 본문·성공 판정·실패·전체 타임아웃을 검증한다. */
class SlackWebhookSenderTest {
    private HttpServer server;
    private ExecutorService executor;
    private URI endpoint;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> request = new AtomicReference<>();
    private final AtomicReference<String> method = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String body = "ok";
    private volatile boolean delayHeaders;
    private volatile boolean delayBody;
    private final NotificationJobHandler.Summary summary = new NotificationJobHandler.Summary(
            42, LocalDateTime.of(2026,9,20,20,0), LocalDateTime.of(2026,9,21,20,0), 3);

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/webhook");
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            method.set(exchange.getRequestMethod());
            request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                if (delayHeaders) Thread.sleep(1500);
                var bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Location", endpoint.resolve("/redirected").toString());
                exchange.sendResponseHeaders(status, bytes.length);
                if (delayBody) { exchange.getResponseBody().flush(); Thread.sleep(1500); }
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            catch (java.io.IOException ignored) { /* 타임아웃 취소 후 클라이언트 연결 종료는 예상된다. */ }
            finally { exchange.close(); }
        });
        server.start();
    }

    @AfterEach void stop() { server.stop(0); executor.shutdownNow(); executor.close(); }
    private SlackWebhookSender sender(Duration timeout) {
        return new SlackWebhookSender(SlackNotificationConfig.createClient(), endpoint, timeout);
    }

    @Test void sendsKoreanSummaryOnceAndAcceptsOk() {
        assertTrue(sender(Duration.ofSeconds(10)).send(summary));
        assertEquals(1, calls.get());
        assertEquals("POST", method.get());
        assertTrue(request.get().contains("3건"));
        assertTrue(request.get().contains("2026-09-21 20:00"));
        assertTrue(request.get().startsWith("{\"text\":"));
        assertFalse(request.get().contains("jobId"));
    }

    @Test void rejectsHttpErrorsRedirectAndUnexpectedSuccessBodyWithoutRetry() {
        var sender = sender(Duration.ofSeconds(10));
        for (int code : new int[]{400,403,404,429,500,302}) {
            status = code;
            assertFalse(sender.send(summary));
        }
        status = 200; body = "invalid_payload";
        assertFalse(sender.send(summary));
        body = "";
        assertFalse(sender.send(summary));
        assertEquals(8, calls.get());
    }

    @Test void rejectsOversizedResponse() {
        body = "x".repeat(2048);
        assertFalse(sender(Duration.ofSeconds(10)).send(summary));
        assertEquals(1, calls.get());
    }

    @Test void timesOutWaitingForHeaders() {
        var sender = sender(Duration.ofMillis(500));
        assertTrue(sender(Duration.ofSeconds(10)).send(summary)); // 로컬 연결 환경을 먼저 확인한다.
        delayHeaders = true;
        assertTimeout(Duration.ofSeconds(3), () -> assertFalse(sender.send(summary)));
        assertEquals(2, calls.get());
    }

    @Test void timesOutWaitingForCompleteBody() {
        var sender = sender(Duration.ofMillis(500));
        assertTrue(sender(Duration.ofSeconds(10)).send(summary));
        delayBody = true;
        assertTimeout(Duration.ofSeconds(3), () -> assertFalse(sender.send(summary)));
        assertEquals(2, calls.get());
    }

    @Test void doesNotSendEmptySummary() {
        assertFalse(sender(Duration.ofSeconds(10)).send(new NotificationJobHandler.Summary(42, summary.start(), summary.end(), 0)));
        assertEquals(0, calls.get());
    }

    @Test void disabledByDefaultEvenWithoutWebhook() {
        try (var context = new AnnotationConfigApplicationContext(SlackNotificationConfig.class)) {
            assertTrue(context.getBeansOfType(NotificationJobHandler.Sender.class).isEmpty());
        }
    }

    @Test void registersActualSenderOnlyWithExplicitFlagsWithoutSendingOnStartup() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("test",
                    java.util.Map.of("app.notification.messaging-enabled", "true",
                            "app.notification.consumer-enabled", "true", "app.notification.slack-enabled", "true",
                            "SLACK_WEBHOOK_URL", "https://hooks.slack.com/services/TFAKE/BFAKE/NotARealSecret")));
            context.register(SlackNotificationConfig.class);
            context.refresh();
            assertInstanceOf(SlackWebhookSender.class, context.getBean(NotificationJobHandler.Sender.class));
            assertEquals(0, calls.get());
        }
    }

    @Test void validatesEndpointWithoutEchoingSecretOnFailure() {
        String fake = "https://hooks.slack.com/services/TFAKE/BFAKE/SecretForValidationOnly";
        assertEquals(URI.create(fake), SlackNotificationConfig.validateEndpoint(fake));
        for (String invalid : new String[]{"", "not a uri SecretForValidationOnly", fake + "?secret=SecretForValidationOnly",
                fake.replace("https:", "http:"), fake.replace("hooks.slack.com", "hooks.slack.com.example.org"),
                fake.replace("hooks.slack.com", "SecretForValidationOnly@hooks.slack.com")}) {
            var error = assertThrows(BusinessException.class, () -> SlackNotificationConfig.validateEndpoint(invalid));
            assertFalse(error.getMessage().contains("SecretForValidationOnly"));
            assertNull(error.getCause());
        }
    }
}
