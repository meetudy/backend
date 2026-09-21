package com.example.demo.messaging;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.notification.NotificationJobPublisher;
import com.example.demo.notification.NotificationMessagingConfig;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 역할: 실제 발행자 설정의 비활성 기본값, 메시지 계약, 라우팅 실패 감지를 검증한다. */
@Tag("external")
class RabbitMqPublisherIntegrationTest {
    @Test
    void messagingIsDisabledByDefault() {
        try (var context = new AnnotationConfigApplicationContext(NotificationMessagingConfig.class)) {
            assertTrue(context.getBeansOfType(NotificationJobPublisher.class).isEmpty());
        }
    }

    @Test
    void confirmsRoutedPersistentJobAndRejectsMissingQueue() {
        String queueName = "integration.publisher." + UUID.randomUUID();
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                    "app.notification.messaging-enabled", "true",
                    "app.notification.queue", queueName,
                    "RABBITMQ_HOST", "127.0.0.1")));
            context.register(NotificationMessagingConfig.class);
            context.refresh();
            var admin = context.getBean(RabbitAdmin.class);
            try {
                var publisher = context.getBean(NotificationJobPublisher.class);
                var template = context.getBean(RabbitTemplate.class);
                assertTrue(context.getBean("notificationQueue", Queue.class).isDurable());
                var deadLetterQueue = context.getBean("notificationDeadLetterQueue", Queue.class);
                assertTrue(deadLetterQueue.isDurable());
                assertTrue(deadLetterQueue.getArguments().isEmpty(), "격리 큐에는 자동 만료/복귀 설정이 없다");
                var invalid = assertThrows(BusinessException.class, () -> publisher.publish(0));
                assertEquals(ErrorCode.INVALID_PARAMETER, invalid.getErrorCode());
                publisher.publish(42);
                var message = template.receive(queueName, 5000);
                assertNotNull(message);
                assertEquals("{\"jobId\":42}", new String(message.getBody(), StandardCharsets.UTF_8));
                assertEquals("application/json", message.getMessageProperties().getContentType());
                assertEquals("42", message.getMessageProperties().getMessageId());
                assertEquals(MessageDeliveryMode.PERSISTENT, message.getMessageProperties().getReceivedDeliveryMode());

                // 없는 큐로 보낸 메시지는 브로커 ACK가 와도 발행 실패로 처리한다.
                var missingQueuePublisher = new NotificationJobPublisher(template, queueName + ".missing");
                var failed = assertThrows(BusinessException.class, () -> missingQueuePublisher.publish(43));
                assertEquals(ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE, failed.getErrorCode());
                System.out.println("Confirmed persistent jobId JSON; unroutable message rejected.");
            } finally {
                admin.deleteQueue(queueName);
                admin.deleteQueue(queueName + ".dlq");
            }
        }
    }
}
