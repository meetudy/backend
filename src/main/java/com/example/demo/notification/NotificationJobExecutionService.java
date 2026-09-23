package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;

/**
 * 역할: 소비자의 실행권 획득·완료를 짧은 독립 트랜잭션으로 확정한다.
 * Slack 호출·ACK는 이 서비스 밖에서 수행한다. 빈 결과는 실행권 없음이며 ACK 판단은 별도다.
 */
@Service
@ConditionalOnProperty(name = "app.notification.messaging-enabled", havingValue = "true")
public class NotificationJobExecutionService {
    private final SubmissionNotificationJobRepository jobs;
    private final TransactionTemplate transactions;

    public NotificationJobExecutionService(SubmissionNotificationJobRepository jobs,
                                           PlatformTransactionManager manager) {
        this.jobs = jobs;
        transactions = new TransactionTemplate(manager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // 잠금 대기를 무한정 유지하지 않는다. 획득 뒤 남은 유효기간은 소비자 연결 시 고려한다.
        transactions.setTimeout(5);
    }

    public Optional<Execution> tryAcquire(long jobId) {
        if (jobId <= 0) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        // UUID.randomUUID는 암호학적으로 강한 난수를 사용하며 실행마다 다른 토큰을 만든다.
        String token = UUID.randomUUID().toString();
        try {
            int updated = transactions.execute(tx -> jobs.acquireExecution(jobId, token));
            return updated == 1 ? Optional.of(new Execution(jobId, token)) : Optional.empty();
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    public boolean complete(Execution execution, SubmissionNotificationJob.Status outcome) {
        if (execution == null || execution.jobId() <= 0 || execution.token() == null
                || execution.token().length() != 36
                || (outcome != SubmissionNotificationJob.Status.SUCCEEDED
                    && outcome != SubmissionNotificationJob.Status.EMPTY)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        try {
            return transactions.execute(tx -> jobs.completeExecution(
                    execution.jobId(), execution.token(), outcome.name())) == 1;
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    public record Execution(long jobId, String token) { }

    /** 토큰 검사·작업 완료·전송된 ID 기록은 함께 커밋하거나 함께 롤백한다. */
    public boolean completeDelivered(Execution execution, java.util.List<Long> ids) {
        if (execution == null || execution.jobId() <= 0 || execution.token() == null || execution.token().length() != 36
                || ids == null || ids.isEmpty() || new java.util.HashSet<>(ids).size() != ids.size()
                || ids.stream().anyMatch(id -> id == null || id <= 0)) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        try {
            return transactions.execute(tx -> {
                if (jobs.completeExecution(execution.jobId(), execution.token(), "SUCCEEDED") != 1) return false;
                for (long id : ids) {
                    // 누락되거나 이미 완료된 제보가 있으면 작업 상태와 앞선 갱신도 함께 롤백한다.
                    if (jobs.recordDelivered(id, execution.jobId()) != 1)
                        throw new BusinessException(ErrorCode.INTERNAL_ERROR);
                }
                return true;
            });
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    public boolean beginAttempt(Execution execution) {
        if (execution == null || execution.jobId() <= 0 || execution.token() == null
                || execution.token().length() != 36) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        try {
            return transactions.execute(tx -> jobs.beginAttempt(execution.jobId(), execution.token())) == 1;
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    /** 재시도 간격은 호출자가 정한다. 최종 10분 기한 판정은 DB 시각으로 수행한다. */
    public boolean fail(Execution execution, int delaySeconds) {
        if (execution == null || execution.jobId() <= 0 || execution.token() == null
                || execution.token().length() != 36 || delaySeconds < 1 || delaySeconds > 600) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        try {
            return transactions.execute(tx -> jobs.failExecution(
                    execution.jobId(), execution.token(), delaySeconds)) == 1;
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }
}
