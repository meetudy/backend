package com.example.demo.notification;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 역할: 명시적으로 활성화한 경우에만 알림 큐와 발행 연결을 등록한다.
 * 기본 exchange는 큐 이름으로 라우팅하므로 첫 전송 경로에는 별도 exchange가 필요 없다.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.notification.messaging-enabled", havingValue = "true")
public class NotificationMessagingConfig {
    @Bean
    CachingConnectionFactory notificationConnectionFactory(
            @Value("${RABBITMQ_HOST:localhost}") String host,
            @Value("${RABBITMQ_PORT:5672}") int port,
            @Value("${RABBITMQ_USERNAME}") String username,
            @Value("${RABBITMQ_PASSWORD}") String password) {
        var connection = new CachingConnectionFactory(host, port);
        connection.setUsername(username);
        connection.setPassword(password);
        connection.setConnectionTimeout(5000);
        connection.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        connection.setPublisherReturns(true);
        return connection;
    }

    @Bean
    Queue notificationQueue(@Value("${app.notification.queue:submission.notification}") String name) {
        // 거절 메시지는 기본 exchange에서 별도 큐로 이동한다. DLQ에는 복귀 경로를 두지 않는다.
        return QueueBuilder.durable(name).deadLetterExchange("").deadLetterRoutingKey(name + ".dlq").build();
    }

    @Bean
    Queue notificationDeadLetterQueue(@Value("${app.notification.queue:submission.notification}") String name) {
        // 조사 전 자동 삭제/재소비하지 않는다. 운영 시 적재량 확인과 수동 정리가 필요하다.
        return new Queue(name + ".dlq", true, false, false);
    }

    @Bean
    RabbitAdmin notificationRabbitAdmin(CachingConnectionFactory notificationConnectionFactory) {
        // 연결이 열릴 때 Queue 빈을 브로커에 선언한다.
        return new RabbitAdmin(notificationConnectionFactory);
    }

    @Bean
    RabbitTemplate notificationRabbitTemplate(CachingConnectionFactory notificationConnectionFactory) {
        var template = new RabbitTemplate(notificationConnectionFactory);
        template.setMandatory(true); // 큐가 없으면 메시지를 반환받아 발행 실패로 판정한다.
        return template;
    }

    @Bean
    NotificationJobPublisher notificationJobPublisher(RabbitTemplate notificationRabbitTemplate,
                                                     @Qualifier("notificationQueue") Queue notificationQueue) {
        return new NotificationJobPublisher(notificationRabbitTemplate, notificationQueue.getName());
    }
}
