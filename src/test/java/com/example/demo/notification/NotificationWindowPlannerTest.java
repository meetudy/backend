package com.example.demo.notification;

import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;

/** 역할: 첫 활성화·20시 경계·누적 범위·실행 기한을 검증한다. */
class NotificationWindowPlannerTest {
    private final LocalDateTime end = LocalDateTime.of(2026, 9, 20, 20, 0);
    @Test void startsAtActivationAndIncludesExactEightPm() {
        var activation = end.minusHours(5);
        assertEquals(new NotificationWindowPlanner.Window(activation, end),
                NotificationWindowPlanner.due(activation, null, end).orElseThrow());
        assertTrue(NotificationWindowPlanner.due(activation, null, end.minusSeconds(1)).isEmpty());
    }
    @Test void activationAtOrAfterEightStartsTomorrow() {
        for (var activation : new LocalDateTime[]{end, end.plusMinutes(1)}) {
            assertTrue(NotificationWindowPlanner.due(activation, null, end.plusMinutes(2)).isEmpty());
            assertEquals(activation, NotificationWindowPlanner.due(activation, null, end.plusDays(1)).orElseThrow().start());
        }
    }
    @Test void retainsUnfinishedRangeAndAdvancesOnlyFromCompletedBoundary() {
        var activation = end.minusDays(3).minusHours(1);
        assertEquals(activation, NotificationWindowPlanner.due(activation, null, end).orElseThrow().start());
        assertEquals(end.minusDays(1), NotificationWindowPlanner.due(activation, end.minusDays(1), end).orElseThrow().start());
        assertTrue(NotificationWindowPlanner.due(activation, end, end).isEmpty());
    }
    @Test void deadlineIsInclusiveAndMissedWindowWaitsUntilTomorrow() {
        var activation = end.minusHours(1);
        assertTrue(NotificationWindowPlanner.due(activation, null, end.plusMinutes(10)).isPresent());
        assertTrue(NotificationWindowPlanner.due(activation, null, end.plusMinutes(10).plusSeconds(1)).isEmpty());
        assertEquals(activation, NotificationWindowPlanner.due(activation, null, end.plusDays(1)).orElseThrow().start());
    }
}
