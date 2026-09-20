package com.example.demo.messaging;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 역할: @RabbitListener의 비동기 수신과 정상 반환 후 AUTO ACK를 실제 브로커로 확인한다.
 * 검증 전용 Spring 컨텍스트만 띄우므로 DB·웹 서버·Slack은 실행하지 않는다.
 */
@Tag("external")
class RabbitMqListenerIntegrationTest {
    @Test
    void listenerReceivesOnAnotherThreadAndAcknowledges() throws Exception {
        var connection = new CachingConnectionFactory("127.0.0.1", 5672);
        connection.setUsername(required("RABBITMQ_USERNAME"));
        connection.setPassword(required("RABBITMQ_PASSWORD"));
        var admin = new RabbitAdmin(connection);
        var queue = new Queue("integration.listener." + UUID.randomUUID(), false, false, false);
        var context = new AnnotationConfigApplicationContext();
        boolean declared = false;
        try {
            admin.declareQueue(queue);
            declared = true;
            context.registerBean("testConnection", CachingConnectionFactory.class, () -> connection);
            context.registerBean("testQueue", Queue.class, () -> queue);
            context.register(TestConfiguration.class);
            context.refresh();

            var template = new RabbitTemplate(connection);
            String producerThread = Thread.currentThread().getName();
            String payload = "asynchronous-submission-notification";
            template.convertAndSend(queue.getName(), payload);

            // sleep 대신 완료 신호를 기다린다. 전송 메서드가 반환됐다고 소비 완료는 아니다.
            Received received = context.getBean(TestConsumer.class).received.get(10, TimeUnit.SECONDS);
            assertEquals(payload, received.body());
            assertNotEquals(producerThread, received.thread());
            System.out.println("Producer thread: " + producerThread);
            System.out.println("Listener thread: " + received.thread());

            // 정상 종료로 진행 중인 리스너 처리/ACK를 마친 뒤 큐를 확인한다.
            context.getBean(RabbitListenerEndpointRegistry.class).stop();
            // ACK가 없었다면 소비 채널 종료 시 재큐잉돼 이 조회에 잡힌다.
            assertNull(template.receive(queue.getName()));
            System.out.println("Listener returned normally; AUTO ACK completed and queue is empty.");
        } finally {
            try {
                if (context.isActive()) {
                    context.getBean(RabbitListenerEndpointRegistry.class).stop();
                }
                // 컨텍스트 종료는 연결 팩토리도 닫으므로 큐 정리를 먼저 한다.
                if (declared) admin.deleteQueue(queue.getName());
            } finally {
                try {
                    context.close();
                } finally {
                    connection.destroy();
                }
            }
        }
    }

    // Boot 전체 자동설정 없이 @RabbitListener를 찾아 소비 컨테이너를 등록한다.
    @Configuration(proxyBeanMethods = false)
    @EnableRabbit
    static class TestConfiguration {
        @Bean
        SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(CachingConnectionFactory connection) {
            var factory = new SimpleRabbitListenerContainerFactory();
            factory.setConnectionFactory(connection);
            factory.setAcknowledgeMode(AcknowledgeMode.AUTO);
            factory.setConcurrentConsumers(1);
            factory.setPrefetchCount(1); // 한 번에 한 건만 받아 흐름을 관찰한다.
            factory.setDefaultRequeueRejected(false); // 검증 오류가 무한 재전달되지 않게 한다.
            return factory;
        }

        @Bean
        TestConsumer testConsumer() {
            return new TestConsumer();
        }
    }

    static class TestConsumer {
        final CompletableFuture<Received> received = new CompletableFuture<>();

        // 큐 이름은 실행마다 달라지므로 testQueue 빈의 이름을 참조한다.
        @RabbitListener(queues = "#{testQueue.name}")
        public void receive(String body) {
            received.complete(new Received(body, Thread.currentThread().getName()));
            // basicAck를 직접 호출하지 않는다. 정상 반환 뒤 컨테이너가 ACK한다.
        }
    }

    record Received(String body, String thread) {}

    private static String required(String name) {
        String value = System.getenv(name);
        assertNotNull(value, name + " must be configured");
        assertFalse(value.isBlank(), name + " must not be blank");
        return value;
    }
}
