package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * 역할: 집계 작업을 독립적으로 커밋한 뒤 ID를 큐에 발행한다.
 * 발행 실패 시에도 저장된 PENDING 작업을 유지한다. 자동 재발행 스케줄러는 별도다.
 */
@Service
@ConditionalOnProperty(name = "app.notification.messaging-enabled", havingValue = "true")
public class NotificationJobDispatchService {
    private final SubmissionNotificationJobRepository jobs;
    private final NotificationJobPublisher publisher;
    private final TransactionTemplate storage;

    public NotificationJobDispatchService(SubmissionNotificationJobRepository jobs,
                                          NotificationJobPublisher publisher,
                                          PlatformTransactionManager manager) {
        this.jobs = jobs;
        this.publisher = publisher;
        storage = new TransactionTemplate(manager);
        // 호출자가 트랜잭션 안에 있어도 작업 저장은 먼저 독립 커밋한다.
        storage.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public long createAndPublish(LocalDateTime start, LocalDateTime end) {
        var job = save(start, end);
        if (job.getStatus() == SubmissionNotificationJob.Status.PENDING) publisher.publish(job.getId());
        return job.getId();
    }

    /** 스케줄러는 저장만 한 뒤 재발행기의 조건부 발행 예약을 사용한다. */
    public long ensureSaved(LocalDateTime start, LocalDateTime end) {
        return save(start, end).getId();
    }

    private SubmissionNotificationJob save(LocalDateTime start, LocalDateTime end) {
        var candidate = SubmissionNotificationJob.pending(start, end);
        if (end.isAfter(LocalDateTime.now(ZoneId.of("Asia/Seoul")))) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "종료되지 않은 집계 범위");
        }
        SubmissionNotificationJob job;
        try {
            try {
                job = storage.execute(tx -> jobs.findByWindowEnd(end)
                        .orElseGet(() -> jobs.saveAndFlush(candidate)));
            } catch (DataIntegrityViolationException ex) {
                if (!isWindowCollision(ex)) throw ex;
                // 실패한 트랜잭션 밖에서 다시 조회해야 rollback-only와 이전 스냅샷을 피한다.
                job = storage.execute(tx -> jobs.findByWindowEnd(end)
                        .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_ERROR)));
            }
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
        Objects.requireNonNull(job);
        if (!job.getWindowStart().equals(start)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "기존 작업의 집계 시작 시각과 다르다");
        }
        return job;
    }

    private static boolean isWindowCollision(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                return name != null && (name.equals("uk_submission_notification_window_end")
                        || name.endsWith(".uk_submission_notification_window_end"));
            }
        }
        return false;
    }
}
