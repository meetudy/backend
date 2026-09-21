package com.example.demo.notification;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import java.time.LocalDateTime;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 역할: 자동 실행 기본 OFF, 활성화 경계, 저장 후 발행 순서와 다음 실행 복구를 검증한다. */
class NotificationScheduleTest {
    private final NotificationActivationService activation = mock(NotificationActivationService.class);
    private final NotificationJobDispatchService dispatch = mock(NotificationJobDispatchService.class);
    private final NotificationJobRepublishService republish = mock(NotificationJobRepublishService.class);
    private final NotificationSchedule schedule = new NotificationSchedule(activation, dispatch, republish);

    @Test
    void disabledByDefault() {
        try (var context = new AnnotationConfigApplicationContext(NotificationSchedule.class)) {
            assertTrue(context.getBeansOfType(NotificationSchedule.class).isEmpty());
        }
    }

    @Test
    void noDueWindowDoesNotCreateOrPublish() {
        when(activation.dueWindow()).thenReturn(Optional.empty());
        schedule.tick();
        verifyNoInteractions(dispatch, republish);
        verify(activation, never()).activateOnce();
    }

    @Test
    void nextTickRecoversFromStorageFailureAndPublishesOnlyAfterStorage() {
        var end = LocalDateTime.of(2026, 9, 21, 20, 0);
        var start = end.minusDays(1);
        when(activation.dueWindow()).thenReturn(Optional.of(new NotificationWindowPlanner.Window(start, end)));
        when(dispatch.ensureSaved(start, end)).thenThrow(new IllegalStateException()).thenReturn(1L);
        when(republish.republishDue(20)).thenReturn(new NotificationJobRepublishService.Result(1, 1, 0, 0));
        assertDoesNotThrow(schedule::tick);
        verifyNoInteractions(republish);
        schedule.tick();
        var order = inOrder(dispatch, republish);
        order.verify(dispatch, times(2)).ensureSaved(start, end);
        order.verify(republish).republishDue(20);
        verify(dispatch, never()).createAndPublish(any(), any());
    }

    @Test
    void cronChecksEveningWindowInKoreanTimezone() throws Exception {
        var annotation = NotificationSchedule.class.getMethod("tick").getAnnotation(Scheduled.class);
        assertEquals("Asia/Seoul", annotation.zone());
        var cron = CronExpression.parse(annotation.cron());
        var end = LocalDateTime.of(2026, 9, 21, 20, 0);
        assertEquals(end, cron.next(end.minusSeconds(1)));
        assertEquals(end.plusSeconds(5), cron.next(end));
        assertEquals(end.plusDays(1), cron.next(end.plusMinutes(11)));
    }
}
