package com.example.demo.notification;

import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 역할: 명시적 소비 활성화와 실제 Handler 등록이 모두 있어야 소비자를 실행한다. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = {"app.notification.messaging-enabled", "app.notification.consumer-enabled"}, havingValue = "true")
public class NotificationConsumerConfig {
    @Bean
    NotificationJobConsumer notificationJobConsumer(NotificationJobConsumer.Handler handler) {
        // 기본 성공 처리기를 두지 않는다. Handler 미등록 상태에서는 기동을 실패시켜 작업 유실을 막는다.
        return new NotificationJobConsumer(handler);
    }

    @Bean
    SimpleMessageListenerContainer notificationListenerContainer(
            CachingConnectionFactory notificationConnectionFactory,
            @Qualifier("notificationQueue") Queue notificationQueue,
            NotificationJobConsumer notificationJobConsumer,
            @Value("${app.notification.consumer-auto-startup:true}") boolean autoStartup) {
        var container = new SimpleMessageListenerContainer(notificationConnectionFactory);
        container.setQueueNames(notificationQueue.getName());
        container.setMessageListener(notificationJobConsumer);
        container.setAcknowledgeMode(AcknowledgeMode.AUTO);
        container.setConcurrentConsumers(1);
        container.setPrefetchCount(1);
        // 종료 중 미완료 전달은 재전달한다. 실제 처리 예외만 아래 ErrorHandler에서 격리한다.
        container.setDefaultRequeueRejected(true);
        container.setErrorHandler(error -> {
            Throwable reason = error;
            // 예외 원문/메시지 본문에는 임의 데이터가 들어갈 수 있어 코드·종류만 기록한다.
            while (reason.getCause() != null
                    && !(reason instanceof com.example.demo.common.exception.BusinessException)) {
                reason = reason.getCause();
            }
            String code = reason instanceof com.example.demo.common.exception.BusinessException business
                    ? business.getErrorCode().name() : reason.getClass().getSimpleName();
            org.slf4j.LoggerFactory.getLogger(NotificationConsumerConfig.class)
                    .warn("Notification delivery rejected for dead-letter routing: {}", code);
            // 도메인 예외를 바꾸지 않고 AMQP 경계에서만 브로커에 재큐잉 없는 거절을 지시한다.
            throw new org.springframework.amqp.AmqpRejectAndDontRequeueException(code);
        });
        container.setAutoStartup(autoStartup);
        container.setShutdownTimeout(15000); // 향후 Slack 전체 타임아웃 10초와 결과 저장에 종료 유예를 준다.
        return container;
    }
}
