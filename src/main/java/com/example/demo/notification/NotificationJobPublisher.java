package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 역할: 저장된 알림 작업 ID를 큐에 전달하고 브로커 수신·라우팅 결과를 확인한다.
 * 성공은 Slack 전송 완료가 아니다. 타임아웃은 발행 여부가 불확실하므로 재전달 중복을 허용해야 한다.
 */
public class NotificationJobPublisher {
    private final RabbitTemplate template;
    private final String queue;

    public NotificationJobPublisher(RabbitTemplate template, String queue) {
        this.template = template;
        this.queue = queue;
    }

    public void publish(long jobId) {
        if (jobId <= 0) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        // 숫자 ID만 포함하는 고정 JSON 계약. 이름·좌표·비밀값은 메시지에 넣지 않는다.
        var message = MessageBuilder.withBody(("{\"jobId\":" + jobId + "}").getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setContentEncoding("UTF-8")
                .setMessageId(Long.toString(jobId))
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        // 같은 작업의 재발행도 개별 전송 확인이 필요하므로 correlation ID는 매번 새로 만든다.
        var correlation = new CorrelationData();
        try {
            template.send("", queue, message, correlation);
            var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
            if (!confirm.ack() || correlation.getReturned() != null) {
                throw new BusinessException(ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE);
        } catch (AmqpException | ExecutionException | TimeoutException ex) {
            throw new BusinessException(ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE);
        }
    }
}
