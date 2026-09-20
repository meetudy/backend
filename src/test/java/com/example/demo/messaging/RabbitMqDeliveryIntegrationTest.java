package com.example.demo.messaging;

import com.rabbitmq.client.GetResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 역할: 실제 로컬 RabbitMQ에서 발행, 미확인 메시지 재전달, ACK를 확인하는 통합 테스트.
 * DB와 Slack은 호출하지 않는다. 매 실행마다 만든 전용 큐만 마지막에 삭제한다.
 */
@Tag("external")
class RabbitMqDeliveryIntegrationTest {
    @Test
    void publishRedeliverAndAcknowledge() {
        var factory = new CachingConnectionFactory("127.0.0.1", 5672);
        factory.setUsername(required("RABBITMQ_USERNAME"));
        factory.setPassword(required("RABBITMQ_PASSWORD"));
        var template = new RabbitTemplate(factory);
        String queue = "integration.ack." + UUID.randomUUID();
        String payload = "submission-notification-test";
        boolean[] declared = {false};
        try {
            template.execute(channel -> {
                // 검증 전용 임시 큐다. 운영 큐의 durable/persistent 정책은 다음 단계다.
                channel.queueDeclare(queue, false, false, false, null);
                declared[0] = true;
                // confirm은 소비 완료가 아니라 브로커가 발행을 확인했다는 뜻이다.
                channel.confirmSelect();
                channel.basicPublish("", queue, null, payload.getBytes(StandardCharsets.UTF_8));
                channel.waitForConfirmsOrDie(5000);
                GetResponse first = channel.basicGet(queue, false);
                assertNotNull(first);
                assertEquals(payload, new String(first.getBody(), StandardCharsets.UTF_8));
                assertFalse(first.getEnvelope().isRedeliver());
                System.out.println("1. Published and received; ACK withheld.");
                // 소비 실패를 명시적으로 모의한다. requeue=true로 같은 메시지를 돌려놓는다.
                channel.basicNack(first.getEnvelope().getDeliveryTag(), false, true);
                GetResponse again = channel.basicGet(queue, false);
                assertNotNull(again);
                assertTrue(again.getEnvelope().isRedeliver());
                assertEquals(payload, new String(again.getBody(), StandardCharsets.UTF_8));
                System.out.println("2. NACK requeued the same message; redelivered=true.");
                // ACK 뒤 같은 채널의 조회까지 완료하면 브로커가 ACK를 처리했는지 확인할 수 있다.
                channel.basicAck(again.getEnvelope().getDeliveryTag(), false);
                assertNull(channel.basicGet(queue, false));
                System.out.println("3. ACK completed; queue is empty.");
                return null;
            });
        } finally {
            try {
                if (declared[0]) {
                    template.execute(channel -> { channel.queueDelete(queue); return null; });
                }
            } finally {
                factory.destroy();
            }
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        assertNotNull(value, name + " must be configured");
        assertFalse(value.isBlank(), name + " must not be blank");
        return value;
    }
}
