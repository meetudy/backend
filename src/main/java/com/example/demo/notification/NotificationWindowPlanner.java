package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

/** 역할: 보관된 활성화 시각과 마지막 완료 경계로 한국 시간 일별 집계 범위를 계산한다. */
public final class NotificationWindowPlanner {
    private NotificationWindowPlanner() { }

    public static Optional<Window> due(LocalDateTime activatedAt, LocalDateTime completedEnd, LocalDateTime now) {
        if (activatedAt == null || now == null || (completedEnd != null && completedEnd.isBefore(activatedAt))) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        var end = now.toLocalDate().atTime(LocalTime.of(20, 0));
        // 당일 20시부터 10분까지 생성 가능. 놓친 날은 다음 날 같은 시작점에서 재집계한다.
        if (now.isBefore(end) || now.isAfter(end.plusMinutes(10))) return Optional.empty();
        var start = completedEnd == null ? activatedAt : completedEnd;
        if (!start.isBefore(end)) return Optional.empty();
        return Optional.of(new Window(start, end));
    }

    public record Window(LocalDateTime start, LocalDateTime end) { }
}
