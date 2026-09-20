package com.example.demo.notification;

import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.annotation.Value;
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
            CachingConnectionFactory notificationConnectionFactory, Queue notificationQueue,
            NotificationJobConsumer notificationJobConsumer,
            @Value("${app.notification.consumer-auto-startup:true}") boolean autoStartup) {
        var container = new SimpleMessageListenerContainer(notificationConnectionFactory);
        container.setQueueNames(notificationQueue.getName());
        container.setMessageListener(notificationJobConsumer);
        container.setAcknowledgeMode(AcknowledgeMode.AUTO);
        container.setConcurrentConsumers(1);
        container.setPrefetchCount(1);
        // 처리 예외에서 메시지를 버리지 않는다. 운영 활성화 전 지연 재시도/격리 정책 연결이 필요하다.
        container.setDefaultRequeueRejected(true);
        container.setAutoStartup(autoStartup);
        container.setShutdownTimeout(15000); // 향후 Slack 전체 타임아웃 10초와 결과 저장에 종료 유예를 준다.
        return container;
    }
}
