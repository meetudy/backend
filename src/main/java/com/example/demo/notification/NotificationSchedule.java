package com.example.demo.notification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** 역할: 한국 시간 20시 집계 생성과 기한 내 재발행을 자동 연결한다. 활성화 행은 자동 생성하지 않는다. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = {"app.notification.messaging-enabled", "app.notification.consumer-enabled",
        "app.notification.scheduling-enabled"}, havingValue = "true")
public class NotificationSchedule {
    private final NotificationActivationService activation;
    private final NotificationJobDispatchService dispatch;
    private final NotificationJobRepublishService republish;

    public NotificationSchedule(NotificationActivationService activation, NotificationJobDispatchService dispatch,
                                NotificationJobRepublishService republish) {
        this.activation = activation;
        this.dispatch = dispatch;
        this.republish = republish;
    }

    // 기한 내 서버 재시작도 복구한다. 5초는 확인 간격이며 실제 재발행은 DB가 120초로 제한한다.
    @Scheduled(cron = "*/5 0-10 20 * * *", zone = "Asia/Seoul")
    public void tick() {
        try {
            var window = activation.dueWindow();
            if (window.isEmpty()) return;
            dispatch.ensureSaved(window.orElseThrow().start(), window.orElseThrow().end());
            var result = republish.republishDue(20);
            if (result.failed() > 0) org.slf4j.LoggerFactory.getLogger(NotificationSchedule.class)
                    .warn("Notification publication failed for {} jobs; retained in DB", result.failed());
        } catch (RuntimeException ex) {
            // 비밀값을 포함할 수 있는 예외 원문 대신 실패 종류만 남긴다. 다음 tick에서 재확인한다.
            org.slf4j.LoggerFactory.getLogger(NotificationSchedule.class)
                    .warn("Notification schedule incomplete: {}", ex.getClass().getSimpleName());
        }
    }
}
