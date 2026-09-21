package com.example.demo.notification;

import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import java.net.URI;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** 역할: 집계 요약을 Slack Incoming Webhook에 한 번 전송하고 성공 여부만 반환한다. */
public final class SlackWebhookSender implements NotificationJobHandler.Sender {
    private final WebClient client;
    private final URI endpoint;
    private final Duration timeout;
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // 운영 URI 검증은 설정 빈이 담당한다. 테스트에서는 루프백 서버를 주입한다.
    SlackWebhookSender(WebClient client, URI endpoint, Duration timeout) {
        this.client = client;
        this.endpoint = endpoint;
        this.timeout = timeout;
    }

    @Override
    public boolean send(NotificationJobHandler.Summary summary) {
        if (summary == null || summary.count() <= 0 || summary.end() == null) return false;
        var text = "[Meetudy 제보 알림]\n" + summary.end().format(DISPLAY_TIME)
                + " 기준 (한국 시간)\n검토가 필요한 미통지 제보가 " + summary.count()
                + "건 있습니다.\n관리자 화면에서 확인해 주세요.";
        try {
            return Boolean.TRUE.equals(client.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(Map.of("text", text))
                    .exchangeToMono(response -> response.bodyToMono(String.class).defaultIfEmpty("")
                            .map(body -> response.statusCode().value() == 200 && "ok".equals(body.trim())))
                    // 연결·전송·응답 본문 수신까지 하나의 기한이다. 내부 재시도는 하지 않는다.
                    .timeout(timeout).block());
        } catch (RuntimeException ex) {
            // WebClient 예외에 비밀 URL이 포함될 수 있다. 원문 로깅/다른 예외의 cause 첨부 금지.
            return false;
        }
    }
}
