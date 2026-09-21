package com.example.demo.messaging;

import com.example.demo.notification.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 역할: 실제 소비 설정의 수신·ACK·중단 후 재전달을 전용 큐에서 검증한다. Slack/DB 호출 없음. */
@Tag("external")
class RabbitMqConsumerIntegrationTest {
    private AnnotationConfigApplicationContext context(String queue, NotificationJobConsumer.Handler handler) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "app.notification.messaging-enabled", "true",
                "app.notification.consumer-enabled", "true",
                "app.notification.consumer-auto-startup", "false",
                "app.notification.queue", queue, "RABBITMQ_HOST", "127.0.0.1")));
        context.registerBean(NotificationJobConsumer.Handler.class, () -> handler);
        context.register(NotificationMessagingConfig.class, NotificationConsumerConfig.class);
        context.refresh();
        return context;
    }

    @Test
    void consumerIsDisabledByDefault() {
        try (var context = new AnnotationConfigApplicationContext(NotificationConsumerConfig.class)) {
            assertTrue(context.getBeansOfType(SimpleMessageListenerContainer.class).isEmpty());
        }
    }

    @Test
    void productionConsumerReceivesJobAndAcknowledgesAfterHandlerReturns() throws Exception {
        String queue = "integration.consumer." + UUID.randomUUID();
        var received = new CompletableFuture<Long>();
        try (var context = context(queue, received::complete)) {
            var admin = context.getBean(RabbitAdmin.class);
            var listener = context.getBean(SimpleMessageListenerContainer.class);
            try {
                context.getBean(NotificationJobPublisher.class).publish(42);
                listener.start();
                assertEquals(42L, received.get(10, TimeUnit.SECONDS));
                listener.stop();
                assertNull(context.getBean(RabbitTemplate.class).receive(queue));
            } finally {
                listener.stop();
                admin.deleteQueue(queue);
                admin.deleteQueue(queue + ".dlq");
            }
        }
    }

    @Test
    void unfinishedDeliveryReturnsToQueueWhenConsumerStops() throws Exception {
        String queue = "integration.consumer." + UUID.randomUUID();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var finished = new CountDownLatch(1);
        try (var context = context(queue, id -> {
            entered.countDown();
            try {
                if (!release.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Handler wait timed out");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            } finally { finished.countDown(); }
        })) {
            var admin = context.getBean(RabbitAdmin.class);
            var listener = context.getBean(SimpleMessageListenerContainer.class);
            try {
                listener.setShutdownTimeout(1000); // 이 중단 검증에서만 종료 유예를 줄인다.
                context.getBean(NotificationJobPublisher.class).publish(43);
                listener.start();
                assertTrue(entered.await(10, TimeUnit.SECONDS));
                listener.stop();
                // stop은 캐시 채널의 물리 종료 완료를 보장하지 않는다. 처리기를 풀기 전에 연결을 끊어
                // 정상 반환 ACK와 채널 종료의 경쟁 없이 실제 미확인 전달의 복구를 검증한다.
                context.getBean(org.springframework.amqp.rabbit.connection.CachingConnectionFactory.class).resetConnection();
                var returned = context.getBean(RabbitTemplate.class).receive(queue, 5000);
                assertNotNull(returned);
                assertTrue(returned.getMessageProperties().isRedelivered());
                assertEquals("43", returned.getMessageProperties().getMessageId());
                assertNull(context.getBean(RabbitTemplate.class).receive(queue + ".dlq"));
                // 브로커에서 재전달을 관찰할 때까지 이전 처리기는 정상 반환하지 않는다.
                release.countDown();
                assertTrue(finished.await(5, TimeUnit.SECONDS));
            } finally {
                release.countDown();
                listener.stop();
                admin.deleteQueue(queue);
                admin.deleteQueue(queue + ".dlq");
            }
        }
    }

    @Test
    void invalidMissingAndTransientFailuresAreIsolatedWhileHealthyMessageContinues() throws Exception {
        String queue = "integration.quarantine." + UUID.randomUUID();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var healthy = new CompletableFuture<Long>();
        try (var context = context(queue, id -> {
            calls.incrementAndGet();
            if (id == 41) throw new com.example.demo.common.exception.BusinessException(
                    com.example.demo.common.exception.ErrorCode.NOTIFICATION_JOB_NOT_FOUND);
            if (id == 42) throw new org.springframework.dao.DataAccessResourceFailureException("simulated outage");
            healthy.complete(id);
        })) {
            var admin = context.getBean(RabbitAdmin.class);
            var listener = context.getBean(SimpleMessageListenerContainer.class);
            var template = context.getBean(RabbitTemplate.class);
            try {
                byte[] malformed = "{\"jobId\":null}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                template.send("", queue, org.springframework.amqp.core.MessageBuilder.withBody(malformed)
                        .setDeliveryMode(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT).build());
                var publisher = context.getBean(NotificationJobPublisher.class);
                publisher.publish(41);
                publisher.publish(42);
                publisher.publish(43);
                listener.start();
                assertEquals(43L, healthy.get(10, TimeUnit.SECONDS));
                listener.stop();
                assertEquals(3, calls.get(), "형식 오류는 처리기로 전달하지 않고 실패도 즉시 재호출하지 않는다");
                assertEquals(3, admin.getQueueInfo(queue + ".dlq").getMessageCount());
                assertEquals(0, admin.getQueueInfo(queue + ".dlq").getConsumerCount());
                for (int i = 0; i < 3; i++) {
                    var isolated = template.receive(queue + ".dlq", 5000);
                    assertNotNull(isolated);
                    if (i == 0) assertArrayEquals(malformed, isolated.getBody());
                    else assertEquals(Integer.toString(40 + i), isolated.getMessageProperties().getMessageId());
                    var death = isolated.getMessageProperties().getXDeathHeader().getFirst();
                    assertEquals("rejected", death.get("reason").toString());
                    assertEquals(queue, death.get("queue").toString());
                    assertEquals(1L, ((Number) death.get("count")).longValue());
                }
                assertNull(template.receive(queue));
                assertNull(template.receive(queue + ".dlq"));
            } finally {
                listener.stop();
                admin.deleteQueue(queue);
                admin.deleteQueue(queue + ".dlq");
            }
        }
    }
}
