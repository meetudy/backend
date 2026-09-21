package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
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
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_JOB_NOT_FOUND)));
            return;
        }
        var execution = ownership.orElseThrow();
        var batch = reads.execute(tx -> {
            var job = jobs.findById(jobId).orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_JOB_NOT_FOUND));
            var activation = jobs.activationTime().orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PARAMETER, "알림 미활성화"));
            var ids = java.util.List.copyOf(submissions.findUnnotifiedSubmissionIds(activation, job.getWindowEnd()));
            return new Batch(new Summary(jobId, activation, job.getWindowEnd(), ids.size()), ids);
        });
        var summary = batch.summary();
        if (summary.count() == 0) {
            requireRecorded(executions.complete(execution, SubmissionNotificationJob.Status.EMPTY));
            return;
        }
        requireRecorded(executions.beginAttempt(execution));
        // 예외/응답 유실도 실패로 기록한다. 성공 결과 DB 저장 실패를 전송 실패로 덮어쓰지 않는다.
        boolean sent;
        try { sent = sender.send(summary); }
        catch (RuntimeException ex) { sent = false; }
        if (sent) requireRecorded(executions.completeDelivered(execution, batch.ids()));
        else requireRecorded(executions.fail(execution, retryDelaySeconds));
    }

    private static void requireRecorded(boolean recorded) {
        if (!recorded) throw new BusinessException(ErrorCode.INTERNAL_ERROR, "알림 실행 결과를 확정하지 못했다");
    }

    public record Summary(long jobId, LocalDateTime start, LocalDateTime end, long count) { }
    private record Batch(Summary summary, java.util.List<Long> ids) { }

    /** 구현체는 전체 요청을 10초 이내 종료해야 한다. 실제 Slack 전송은 별도 플래그로 활성화한다. */
    @FunctionalInterface
    public interface Sender { boolean send(Summary summary); }
}
