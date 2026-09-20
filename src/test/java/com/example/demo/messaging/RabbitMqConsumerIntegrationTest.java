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
                listener.stop(); // 종료 유예를 넘긴 미확인 메시지는 채널 종료로 큐에 반환된다.
                release.countDown();
                assertTrue(finished.await(5, TimeUnit.SECONDS));
                var returned = context.getBean(RabbitTemplate.class).receive(queue, 5000);
                assertNotNull(returned);
                assertTrue(returned.getMessageProperties().isRedelivered());
                assertEquals("43", returned.getMessageProperties().getMessageId());
            } finally {
                release.countDown();
                listener.stop();
                admin.deleteQueue(queue);
            }
        }
    }
}
