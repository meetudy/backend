package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.time.LocalDateTime;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 역할: 집계·전송·완료/재시도 저장 순서와 소유권 상실 시 미전송을 검증한다. */
class NotificationJobHandlerTest {
    private final NotificationJobExecutionService executions = mock(NotificationJobExecutionService.class);
    private final SubmissionNotificationJobRepository jobs = mock(SubmissionNotificationJobRepository.class);
    private final PlaceSubmissionRepository submissions = mock(PlaceSubmissionRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final FakeNotificationSender sender = new FakeNotificationSender();
    private final NotificationJobExecutionService.Execution owner = new NotificationJobExecutionService.Execution(42, "12345678-1234-4234-8234-123456789012");
    private NotificationJobHandler handler;

    @BeforeEach
    void setup() {
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(executions.tryAcquire(42)).thenReturn(Optional.of(owner));
        when(executions.beginAttempt(owner)).thenReturn(true);
        when(executions.complete(eq(owner), any())).thenReturn(true);
        when(executions.completeDelivered(eq(owner), anyList())).thenReturn(true);
        when(executions.fail(owner, 60)).thenReturn(true);
        var end = LocalDateTime.of(2026, 9, 20, 20, 0);
        when(jobs.findById(42L)).thenReturn(Optional.of(SubmissionNotificationJob.pending(end.minusDays(1), end)));
        when(jobs.activationTime()).thenReturn(Optional.of(end.minusDays(1)));
        when(submissions.findUnnotifiedSubmissionIds(any(), any())).thenReturn(java.util.List.of(1L,2L,3L));
        handler = new NotificationJobHandler(executions, jobs, submissions, sender, manager, 60);
    }

    @Test
    void successRecordsCompletionAfterSendingSummary() {
        doAnswer(call -> {
            assertEquals(3, sender.received().getFirst().count());
            return true;
        }).when(executions).completeDelivered(owner, java.util.List.of(1L,2L,3L));
        handler.handle(42);
        verify(executions).beginAttempt(owner);
        verify(executions).completeDelivered(owner, java.util.List.of(1L,2L,3L));
    }

    @Test
    void emptyDoesNotSendOrCountAttempt() {
        when(submissions.findUnnotifiedSubmissionIds(any(), any())).thenReturn(java.util.List.of());
        handler.handle(42);
        assertTrue(sender.received().isEmpty());
        verify(executions, never()).beginAttempt(any());
        verify(executions).complete(owner, SubmissionNotificationJob.Status.EMPTY);
    }

    @Test
    void sendFailureMustBeRecordedBeforeReturning() {
        sender.succeed(false);
        handler.handle(42);
        verify(executions).fail(owner, 60);
        verify(executions, never()).complete(any(), any());
        when(executions.fail(owner, 60)).thenReturn(false);
        assertThrows(BusinessException.class, () -> handler.handle(42));
    }

    @Test
    void lostOwnershipPreventsSending() {
        when(executions.beginAttempt(owner)).thenReturn(false);
        assertThrows(BusinessException.class, () -> handler.handle(42));
        assertTrue(sender.received().isEmpty());
    }

    @Test
    void completionFailureDoesNotOverwriteSuccessfulSendWithRetry() {
        when(executions.completeDelivered(owner, java.util.List.of(1L,2L,3L))).thenReturn(false);
        assertThrows(BusinessException.class, () -> handler.handle(42));
        verify(executions, never()).fail(any(), anyInt());
    }

    @Test
    void duplicateDeliveryWithoutOwnershipDoesNotSendAndMissingRowFails() {
        when(executions.tryAcquire(42)).thenReturn(Optional.empty());
        handler.handle(42);
        assertTrue(sender.received().isEmpty());
        verifyNoInteractions(submissions);
        when(jobs.findById(42L)).thenReturn(Optional.empty());
        assertEquals(com.example.demo.common.exception.ErrorCode.NOTIFICATION_JOB_NOT_FOUND,
                assertThrows(BusinessException.class, () -> handler.handle(42)).getErrorCode());
    }

    @Test
    void databaseFailureIsNotClassifiedAsMissingJob() {
        when(executions.tryAcquire(42)).thenReturn(Optional.empty());
        var unavailable = new org.springframework.dao.DataAccessResourceFailureException("database unavailable");
        when(jobs.findById(42L)).thenThrow(unavailable);
        assertSame(unavailable, assertThrows(org.springframework.dao.DataAccessResourceFailureException.class,
                () -> handler.handle(42)));
        assertTrue(sender.received().isEmpty());
    }
}
