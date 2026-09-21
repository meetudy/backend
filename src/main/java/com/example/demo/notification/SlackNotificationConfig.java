package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import java.net.URI;
import java.time.Duration;

/** 역할: 명시적으로 Slack 전송을 활성화한 경우에만 검증한 비밀 URL로 실제 Sender를 등록한다. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = {"app.notification.messaging-enabled", "app.notification.consumer-enabled",
        "app.notification.slack-enabled"}, havingValue = "true")
public class SlackNotificationConfig {
    @Bean
    NotificationJobHandler.Sender slackWebhookSender(@Value("${SLACK_WEBHOOK_URL:}") String webhookUrl) {
        URI endpoint = validateEndpoint(webhookUrl);
        return new SlackWebhookSender(createClient(), endpoint, Duration.ofSeconds(10));
    }

    static WebClient createClient() {
        var http = HttpClient.create().followRedirect(false).disableRetry(true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 3000);
        return WebClient.builder().clientConnector(new ReactorClientHttpConnector(http))
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(1024)).build();
    }

    static URI validateEndpoint(String raw) {
        try {
            var uri = URI.create(raw);
            if ("https".equals(uri.getScheme()) && "hooks.slack.com".equals(uri.getHost())
                    && uri.getPort() == -1 && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getRawPath().matches("/services/[A-Za-z0-9]+/[A-Za-z0-9]+/[A-Za-z0-9]+")) return uri;
        } catch (RuntimeException ignored) { /* 입력값을 포함한 파싱 예외를 외부로 전달하지 않는다. */ }
        throw new BusinessException(ErrorCode.NOTIFICATION_SLACK_CONFIGURATION_INVALID);
    }
}
