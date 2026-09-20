package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.ReviewStatus;
import com.example.demo.place.entity.SubmitterType;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/**
 * 역할: 실행권·집계·전송·결과 커밋을 연결한다. 전송기는 주입하며 외부 호출 중 DB 트랜잭션을 유지하지 않는다.
 * 정상 반환 뒤 소비 컨테이너가 ACK한다. DB 장애·결과 저장 거절은 예외로 전달한다.
 */
@Service
@ConditionalOnProperty(name = {"app.notification.messaging-enabled", "app.notification.consumer-enabled"}, havingValue = "true")
public class NotificationJobHandler implements NotificationJobConsumer.Handler {
    private final NotificationJobExecutionService executions;
    private final SubmissionNotificationJobRepository jobs;
    private final PlaceSubmissionRepository submissions;
    private final Sender sender;
    private final int retryDelaySeconds;
    private final TransactionTemplate reads;

    public NotificationJobHandler(NotificationJobExecutionService executions,
                                  SubmissionNotificationJobRepository jobs,
                                  PlaceSubmissionRepository submissions, Sender sender,
                                  PlatformTransactionManager manager,
                                  @Value("${app.notification.retry-delay-seconds}") int retryDelaySeconds) {
        if (retryDelaySeconds < 1 || retryDelaySeconds > 600) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        this.executions = executions;
        this.jobs = jobs;
        this.submissions = submissions;
        this.sender = sender;
        this.retryDelaySeconds = retryDelaySeconds;
        reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        reads.setTimeout(5);
    }

    @Override
    public void handle(long jobId) {
        var ownership = executions.tryAcquire(jobId);
        if (ownership.isEmpty()) {
            // 미완료 작업은 DB에서 복구한다. 없는 작업은 정상 완료로 간주하지 않는다.
            reads.execute(tx -> jobs.findById(jobId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PARAMETER)));
            return;
        }
        var execution = ownership.orElseThrow();
        var summary = reads.execute(tx -> {
            var job = jobs.findById(jobId).orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PARAMETER));
            long count = submissions.countBySubmitterTypeAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                    SubmitterType.ANONYMOUS, ReviewStatus.PENDING, job.getWindowStart(), job.getWindowEnd());
            return new Summary(jobId, job.getWindowStart(), job.getWindowEnd(), count);
        });
        if (summary.count() == 0) {
            requireRecorded(executions.complete(execution, SubmissionNotificationJob.Status.EMPTY));
            return;
        }
        requireRecorded(executions.beginAttempt(execution));
        // 예외/응답 유실도 실패로 기록한다. 성공 결과 DB 저장 실패를 전송 실패로 덮어쓰지 않는다.
        boolean sent;
        try { sent = sender.send(summary); }
        catch (RuntimeException ex) { sent = false; }
        if (sent) requireRecorded(executions.complete(execution, SubmissionNotificationJob.Status.SUCCEEDED));
        else requireRecorded(executions.fail(execution, retryDelaySeconds));
    }

    private static void requireRecorded(boolean recorded) {
        if (!recorded) throw new BusinessException(ErrorCode.INTERNAL_ERROR, "알림 실행 결과를 확정하지 못했다");
    }

    public record Summary(long jobId, LocalDateTime start, LocalDateTime end, long count) { }

    /** 구현체는 전체 요청을 10초 이내 종료해야 한다. 현재 실제 네트워크 전송 구현체는 없다. */
    @FunctionalInterface
    public interface Sender { boolean send(Summary summary); }
}
