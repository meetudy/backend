package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** 역할: 최초 작업의 범위·대기 상태와 DB 시각 정밀도 경계를 검증한다. */
class SubmissionNotificationJobTest {
    private final LocalDateTime end = LocalDateTime.of(2026, 9, 20, 20, 0);

    @Test
    void newJobRemainsDueUntilConsumerHandlesIt() {
        var start = end.minusHours(5).withNano(123_456_000);
        var job = SubmissionNotificationJob.pending(start, end);
        assertAll(
                () -> assertEquals(start, job.getWindowStart()),
                () -> assertEquals(end, job.getWindowEnd()),
                () -> assertEquals(end, job.getNextAttemptAt()),
                () -> assertEquals(SubmissionNotificationJob.Status.PENDING, job.getStatus()),
                () -> assertEquals(0, job.getAttemptCount()));
    }

    @Test
    void rejectsEmptyReversedAndMissingBoundaries() {
        assertInvalid(end, end);
        assertInvalid(end.plusSeconds(1), end);
        assertInvalid(null, end);
        assertInvalid(end.minusHours(1), null);
    }

    @Test
    void rejectsPrecisionThatMysqlCannotPreserve() {
        assertInvalid(end.minusHours(1).plusNanos(1), end);
        assertInvalid(end.minusHours(1), end.plusNanos(1));
    }

    private void assertInvalid(LocalDateTime start, LocalDateTime finish) {
        var exception = assertThrows(BusinessException.class,
                () -> SubmissionNotificationJob.pending(start, finish));
        assertEquals(ErrorCode.INVALID_PARAMETER, exception.getErrorCode());
    }
}
