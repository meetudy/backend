package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 역할: 실제 DB 없이 저장 커밋·롤백과 큐 발행의 호출 경계 및 실패 경로를 검증한다. */
class NotificationJobDispatchServiceTest {
    private final SubmissionNotificationJobRepository jobs = mock(SubmissionNotificationJobRepository.class);
    private final NotificationJobPublisher publisher = mock(NotificationJobPublisher.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final SimpleTransactionStatus transaction = new SimpleTransactionStatus();
    private final LocalDateTime end = LocalDateTime.of(2026, 9, 19, 20, 0);
    private final LocalDateTime start = end.minusDays(1);
    private final SubmissionNotificationJob saved = SubmissionNotificationJob.pending(start, end);
    private NotificationJobDispatchService service;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(saved, "id", 42L);
        when(manager.getTransaction(any())).thenReturn(transaction);
        when(jobs.findByWindowEnd(end)).thenReturn(Optional.empty());
        when(jobs.saveAndFlush(any())).thenReturn(saved);
        service = new NotificationJobDispatchService(jobs, publisher, manager);
    }

    @Test
    void publishesOnlyAfterIndependentCommit() {
        assertEquals(42L, service.createAndPublish(start, end));
        var order = inOrder(manager, jobs, publisher);
        order.verify(manager).getTransaction(argThat(definition ->
                definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        order.verify(jobs).findByWindowEnd(end);
        order.verify(jobs).saveAndFlush(any());
        order.verify(manager).commit(transaction);
        order.verify(publisher).publish(42L);
    }

    @Test
    void publishFailureDoesNotRollBackCommittedJob() {
        doThrow(new BusinessException(ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE)).when(publisher).publish(42L);
        assertEquals(ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE,
                assertThrows(BusinessException.class, () -> service.createAndPublish(start, end)).getErrorCode());
        verify(manager).commit(transaction);
        verify(manager, never()).rollback(any());
        assertEquals(SubmissionNotificationJob.Status.PENDING, saved.getStatus());
    }

    @Test
    void commitFailurePreventsPublication() {
        doThrow(new TransactionSystemException("commit failed")).when(manager).commit(transaction);
        assertThrows(TransactionSystemException.class, () -> service.createAndPublish(start, end));
        verifyNoInteractions(publisher);
    }

    @Test
    void repeatedRequestReusesPendingJob() {
        when(jobs.findByWindowEnd(end)).thenReturn(Optional.of(saved));
        assertEquals(42L, service.createAndPublish(start, end));
        verify(jobs, never()).saveAndFlush(any());
        verify(publisher).publish(42L);
    }

    @Test
    void collisionRollsBackBeforeReadingWinnerInNewTransaction() {
        var second = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(transaction, second);
        when(jobs.findByWindowEnd(end)).thenReturn(Optional.empty(), Optional.of(saved));
        when(jobs.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate",
                new ConstraintViolationException("duplicate", new SQLException(),
                        "uk_submission_notification_window_end")));
        assertEquals(42L, service.createAndPublish(start, end));
        var order = inOrder(manager, jobs, publisher);
        order.verify(manager).getTransaction(any());
        order.verify(jobs).findByWindowEnd(end);
        order.verify(jobs).saveAndFlush(any());
        order.verify(manager).rollback(transaction);
        order.verify(manager).getTransaction(any());
        order.verify(jobs).findByWindowEnd(end);
        order.verify(manager).commit(second);
        order.verify(publisher).publish(42L);
    }

    @Test
    void unrelatedConstraintFailureIsNotTreatedAsDuplicate() {
        when(jobs.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("other constraint"));
        assertEquals(ErrorCode.INTERNAL_ERROR,
                assertThrows(BusinessException.class, () -> service.createAndPublish(start, end)).getErrorCode());
        verify(manager).rollback(transaction);
        verifyNoInteractions(publisher);
    }

    @Test
    void differentWindowStartAndTerminalJobsAreNotPublished() {
        when(jobs.findByWindowEnd(end)).thenReturn(Optional.of(saved));
        assertThrows(BusinessException.class, () -> service.createAndPublish(start.minusDays(1), end));
        for (var status : SubmissionNotificationJob.Status.values()) {
            if (status == SubmissionNotificationJob.Status.PENDING) continue;
            ReflectionTestUtils.setField(saved, "status", status);
            assertEquals(42L, service.createAndPublish(start, end));
        }
        verifyNoInteractions(publisher);
    }

    @Test
    void futureWindowIsRejectedBeforeStorage() {
        assertThrows(BusinessException.class, () -> service.createAndPublish(start, end.plusYears(100)));
        verifyNoInteractions(jobs, publisher, manager);
    }
}
