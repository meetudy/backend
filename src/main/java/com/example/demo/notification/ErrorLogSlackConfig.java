package com.example.demo.notification;

import ch.qos.logback.classic.LoggerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.ObjectMapper;

/** 역할: 제보 알림과 독립된 설정으로 ERROR 로그 전송을 연결하고 종료 시 연결을 해제한다. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.error-alert.enabled", havingValue = "true")
public class ErrorLogSlackConfig {
    @Bean(destroyMethod = "close")
    AutoCloseable errorLogSlackRegistration(Environment environment,
            @Value("${SLACK_WEBHOOK_URL:}") String webhookUrl) {
        URI endpoint = SlackNotificationConfig.validateEndpoint(webhookUrl);
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var mapper = new ObjectMapper();
        var appender = new ErrorLogSlackAppender(message -> send(client, endpoint, mapper, message),
                String.join(",", environment.getActiveProfiles()), configuredSecrets(environment, webhookUrl));
        var context = (LoggerContext) LoggerFactory.getILoggerFactory();
        var root = context.getLogger(Logger.ROOT_LOGGER_NAME);
        appender.setContext(context);
        appender.setName("ERROR_SLACK");
        appender.start();
        root.addAppender(appender);
        return () -> {
            root.detachAppender(appender);
            appender.stop();
            client.shutdownNow();
        };
    }

    static void send(HttpClient client, URI endpoint, ObjectMapper mapper, String message) {
        try {
            // plain_text로 로그 속 멘션이나 링크 문법이 Slack의 지시로 해석되지 않게 한다.
            var payload = java.util.Map.of("blocks", List.of(java.util.Map.of("type", "section",
                    "text", java.util.Map.of("type", "plain_text", "text", message))));
            var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build();
            // HTTP 200이면 성공으로 본다. 응답 본문을 보관하지 않아 큰 응답의 메모리 사용을 막는다.
            var response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() != 200) throw new java.io.IOException("Rejected");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Error log Slack delivery interrupted");
        } catch (Exception failure) {
            // HTTP 예외에 비밀 URL이 포함될 수 있으므로 원래 예외를 cause로 붙이지 않는다.
            throw new IllegalStateException("Error log Slack delivery failed");
        }
    }

    private static List<String> configuredSecrets(Environment environment, String webhookUrl) {
        var secrets = new ArrayList<String>();
        secrets.add(webhookUrl);
        for (String name : System.getenv().keySet()) {
            if (name.matches("(?i).*(PASSWORD|SECRET|TOKEN|API_KEY|WEBHOOK).*")) {
                secrets.add(environment.getProperty(name, ""));
            }
        }
        for (String name : List.of("spring.datasource.password", "spring.rabbitmq.password", "kakao.local.api-key")) {
            secrets.add(environment.getProperty(name, ""));
        }
        return secrets;
    }
}
