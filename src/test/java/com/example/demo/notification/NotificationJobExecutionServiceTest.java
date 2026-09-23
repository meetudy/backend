package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 역할: DB 조건부 UPDATE 결과와 커밋 경계를 검증한다. 실제 MySQL 동시성 검증은 별도다. */
class NotificationJobExecutionServiceTest {
    private final SubmissionNotificationJobRepository jobs = mock(SubmissionNotificationJobRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final SimpleTransactionStatus tx = new SimpleTransactionStatus();
    private NotificationJobExecutionService service;

    @BeforeEach
    void setup() {
        when(manager.getTransaction(any())).thenReturn(tx);
        service = new NotificationJobExecutionService(jobs, manager);
    }

    @Test
    void returnsOwnershipOnlyAfterCommitAndUsesNewTokenEveryTime() {
        when(jobs.acquireExecution(eq(42L), anyString())).thenReturn(1);
        var first = service.tryAcquire(42).orElseThrow();
        var order = inOrder(manager, jobs);
        order.verify(manager).getTransaction(argThat(definition ->
                definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        order.verify(jobs).acquireExecution(42, first.token());
        order.verify(manager).commit(tx);
        assertEquals(42, first.jobId());
        assertEquals(36, first.token().length());
        assertNotEquals(first.token(), service.tryAcquire(42).orElseThrow().token());
    }

    @Test
    void noUpdatedRowMeansNoOwnership() {
        when(jobs.acquireExecution(eq(42L), anyString())).thenReturn(0);
        assertTrue(service.tryAcquire(42).isEmpty());
    }

    @Test
    void commitFailureNeverReturnsOwnership() {
        when(jobs.acquireExecution(eq(42L), anyString())).thenReturn(1);
        doThrow(new TransactionSystemException("commit failed")).when(manager).commit(tx);
        assertThrows(TransactionSystemException.class, () -> service.tryAcquire(42));
    }

    @Test
    void completionUsesExactTokenAndReportsRejectedStaleOwnership() {
        var execution = new NotificationJobExecutionService.Execution(42, "12345678-1234-4234-8234-123456789012");
        when(jobs.completeExecution(42, execution.token(), "SUCCEEDED")).thenReturn(1, 0);
        assertTrue(service.complete(execution, SubmissionNotificationJob.Status.SUCCEEDED));
        assertFalse(service.complete(execution, SubmissionNotificationJob.Status.SUCCEEDED));
        when(jobs.completeExecution(42, execution.token(), "EMPTY")).thenReturn(1);
        assertTrue(service.complete(execution, SubmissionNotificationJob.Status.EMPTY));
    }

    @Test
    void invalidRequestsDoNotReachDatabase() {
        assertThrows(BusinessException.class, () -> service.tryAcquire(0));
        assertThrows(BusinessException.class, () -> service.complete(null, SubmissionNotificationJob.Status.EMPTY));
        var execution = new NotificationJobExecutionService.Execution(42, "12345678-1234-4234-8234-123456789012");
        assertThrows(BusinessException.class, () -> service.complete(execution, SubmissionNotificationJob.Status.PENDING));
        verifyNoInteractions(jobs, manager);
    }

    @Test
    void missingOrPreviouslyNotifiedSubmissionRollsBackEntireCompletion() {
        var execution = new NotificationJobExecutionService.Execution(42, "12345678-1234-4234-8234-123456789012");
        when(jobs.completeExecution(42, execution.token(), "SUCCEEDED")).thenReturn(1);
        when(jobs.recordDelivered(1, 42)).thenReturn(1);
        when(jobs.recordDelivered(2, 42)).thenReturn(0);
        assertThrows(BusinessException.class, () -> service.completeDelivered(execution, java.util.List.of(1L, 2L)));
        verify(manager).rollback(tx);
        verify(manager, never()).commit(any());
    }

    @Test
    void staleOwnerCannotMarkSubmissionsDelivered() {
        var execution = new NotificationJobExecutionService.Execution(42, "12345678-1234-4234-8234-123456789012");
        when(jobs.completeExecution(42, execution.token(), "SUCCEEDED")).thenReturn(0);
        assertFalse(service.completeDelivered(execution, java.util.List.of(1L)));
        verify(jobs, never()).recordDelivered(anyLong(), anyLong());
    }
}
