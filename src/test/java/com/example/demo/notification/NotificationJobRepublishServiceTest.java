package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.*;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 역할: 재발행 기한·상태 재확인·개별 실패 격리를 DB 없는 대역 테스트로 검증한다. */
class NotificationJobRepublishServiceTest {
    private final SubmissionNotificationJobRepository jobs = mock(SubmissionNotificationJobRepository.class);
    private final NotificationJobPublisher publisher = mock(NotificationJobPublisher.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final LocalDateTime now = LocalDateTime.of(2026, 9, 20, 20, 5);
    private final Clock clock = Clock.fixed(now.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
    private NotificationJobRepublishService service;

    @BeforeEach
    void setup() {
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(jobs.reservePublication(anyLong())).thenReturn(1);
        service = new NotificationJobRepublishService(jobs, publisher, manager, clock);
    }

    private SubmissionNotificationJob job(long id, LocalDateTime end) {
        var job = SubmissionNotificationJob.pending(end.minusDays(1), end);
        ReflectionTestUtils.setField(job, "id", id);
        when(jobs.findById(id)).thenReturn(Optional.of(job));
        return job;
    }

    private void candidates(SubmissionNotificationJob... values) {
        when(jobs.findRepublishCandidates(any(), any(), any())).thenReturn(List.of(values));
    }

    @Test
    void continuesAfterIndividualPublishFailureWithoutChangingJob() {
        var first = job(1, now.minusMinutes(5));
        var second = job(2, now.minusMinutes(4));
        candidates(first, second);
        doThrow(new BusinessException(ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE)).when(publisher).publish(1);
        assertEquals(new NotificationJobRepublishService.Result(2, 1, 1, 0), service.republishDue(20));
        verify(publisher).publish(2);
        assertEquals(SubmissionNotificationJob.Status.PENDING, first.getStatus());
        assertEquals(0, first.getAttemptCount());
        verify(jobs, never()).save(any());
        verify(jobs).findRepublishCandidates(eq(now),
                eq(now.minusMinutes(10)), argThat(page -> page.getPageNumber() == 0 && page.getPageSize() == 20));
        var order = inOrder(manager, publisher);
        order.verify(manager).getTransaction(any());
        order.verify(manager).commit(any());
        order.verify(manager).getTransaction(any());
        order.verify(manager).commit(any());
        order.verify(publisher).publish(1);
    }

    @Test
    void rechecksStatusDueTimeAndMissingRows() {
        var done = job(1, now.minusMinutes(5));
        var future = job(2, now.minusMinutes(5));
        var missing = job(3, now.minusMinutes(5));
        candidates(done, future, missing);
        ReflectionTestUtils.setField(done, "status", SubmissionNotificationJob.Status.SUCCEEDED);
        ReflectionTestUtils.setField(future, "nextAttemptAt", now.plusMinutes(1));
        when(jobs.findById(3L)).thenReturn(Optional.empty());
        assertEquals(new NotificationJobRepublishService.Result(3, 0, 0, 3), service.republishDue(20));
        verifyNoInteractions(publisher);
    }

    @Test
    void includesTenMinuteBoundaryButRejectsExpiredAndFutureWindows() {
        candidates(job(1, now.minusMinutes(10)), job(2, now.minusMinutes(10).minusSeconds(1)),
                job(3, now.plusMinutes(1)));
        assertEquals(new NotificationJobRepublishService.Result(3, 1, 0, 2), service.republishDue(20));
        verify(publisher).publish(1);
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void skipsAllNonPendingStates() {
        long id = 1;
        for (var status : SubmissionNotificationJob.Status.values()) {
            if (status == SubmissionNotificationJob.Status.PENDING || status == SubmissionNotificationJob.Status.RETRY_WAIT) continue;
            var value = job(id++, now.minusMinutes(1));
            ReflectionTestUtils.setField(value, "status", status);
            candidates(value);
            assertEquals(1, service.republishDue(10).skipped());
        }
        verifyNoInteractions(publisher);
    }

    @Test
    void emptyBatchAndInvalidLimitsDoNotPublish() {
        candidates();
        assertEquals(new NotificationJobRepublishService.Result(0, 0, 0, 0), service.republishDue(1));
        assertThrows(BusinessException.class, () -> service.republishDue(0));
        assertThrows(BusinessException.class, () -> service.republishDue(101));
        verifyNoInteractions(publisher);
    }

    @Test
    void skipsWhenAnotherServerReservedPublication() {
        candidates(job(1, now.minusMinutes(1)));
        when(jobs.reservePublication(1L)).thenReturn(0);
        assertEquals(new NotificationJobRepublishService.Result(1, 0, 0, 1), service.republishDue(20));
        verifyNoInteractions(publisher);
    }

    @Test
    void unexpectedPublisherErrorIsNotSilenced() {
        candidates(job(1, now.minusMinutes(1)));
        doThrow(new BusinessException(ErrorCode.INVALID_PARAMETER)).when(publisher).publish(1);
        assertEquals(ErrorCode.INVALID_PARAMETER,
                assertThrows(BusinessException.class, () -> service.republishDue(10)).getErrorCode());
    }
}
