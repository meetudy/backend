package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** 역할: 실제 Slack 대신 로컬 HTTP 서버로 전송 형식·실패 격리·기능 플래그를 검증한다. */
class ErrorLogSlackConfigTest {
    private HttpServer server;

    @AfterEach
    void close() { if (server != null) server.stop(0); }

    private URI endpoint(int status, AtomicReference<String> body, AtomicInteger calls) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/slack", exchange -> {
            calls.incrementAndGet();
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            assertEquals("application/json", exchange.getRequestHeaders().getFirst("Content-Type"));
            byte[] response = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/slack");
    }

    @Test
    void sendsPlainTextWithoutInterpretingMentions() throws Exception {
        var body = new AtomicReference<String>();
        var calls = new AtomicInteger();
        var endpoint = endpoint(200, body, calls);
        try (var client = HttpClient.newHttpClient()) {
            ErrorLogSlackConfig.send(client, endpoint, new ObjectMapper(), "오류\n<!channel> \"quoted\"");
        }
        var text = new ObjectMapper().readTree(body.get()).get("blocks").get(0).get("text");
        assertEquals("plain_text", text.get("type").asText());
        assertEquals("오류\n<!channel> \"quoted\"", text.get("text").asText());
        assertEquals(1, calls.get());
    }

    @Test
    void failureDoesNotRetryOrExposeEndpoint() throws Exception {
        var calls = new AtomicInteger();
        var endpoint = endpoint(429, new AtomicReference<>(), calls);
        try (var client = HttpClient.newHttpClient()) {
            var failure = assertThrows(IllegalStateException.class,
                    () -> ErrorLogSlackConfig.send(client, endpoint, new ObjectMapper(), "error"));
            assertNull(failure.getCause());
            assertFalse(failure.getMessage().contains(endpoint.toString()));
        }
        assertEquals(1, calls.get());
    }

    @Test
    void disabledByDefaultWithoutWebhookOrDatabase() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.register(ErrorLogSlackConfig.class);
            context.refresh();
            assertFalse(context.containsBean("errorLogSlackRegistration"));
        }
    }

    @Test
    void validatesWebhookBeforeRegisteringAppender() {
        assertThrows(BusinessException.class, () -> new ErrorLogSlackConfig()
                .errorLogSlackRegistration(new MockEnvironment(), "http://untrusted.example/secret"));
    }

    @Test
    void enabledRegistrationIsIndependentAndDetachesOnClose() {
        var root = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
                .getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        ErrorLogSlackAppender registered;
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment().withProperty("app.error-alert.enabled", "true")
                    .withProperty("SLACK_WEBHOOK_URL", "https://hooks.slack.com/services/TEST/TEST/TEST"));
            context.register(ErrorLogSlackConfig.class);
            context.refresh();
            registered = (ErrorLogSlackAppender) root.getAppender("ERROR_SLACK");
            assertNotNull(registered);
            assertTrue(registered.isStarted());
            // 이 테스트는 연결 수명만 확인한다. 실제 ERROR 로그나 외부 요청은 발생시키지 않는다.
        }
        assertNull(root.getAppender("ERROR_SLACK"));
        assertFalse(registered.isStarted());
    }
}
