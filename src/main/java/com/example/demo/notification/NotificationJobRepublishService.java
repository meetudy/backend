package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 역할: 기한 내 대기 작업과 만료 실행권 작업을 한 배치 재발행한다. 스케줄러가 반복 호출한다.
 * 발행 성공은 Slack 완료가 아니므로 상태·전송 시도 횟수를 변경하지 않는다.
 */
@Service
@ConditionalOnProperty(name = "app.notification.messaging-enabled", havingValue = "true")
public class NotificationJobRepublishService {
    private final SubmissionNotificationJobRepository jobs;
    private final NotificationJobPublisher publisher;
    private final TransactionTemplate reads;
    private final Clock clock;
    private final TransactionTemplate reservations;

    @org.springframework.beans.factory.annotation.Autowired
    public NotificationJobRepublishService(SubmissionNotificationJobRepository jobs,
                                          NotificationJobPublisher publisher,
                                          PlatformTransactionManager manager) {
        this(jobs, publisher, manager, Clock.system(ZoneId.of("Asia/Seoul")));
    }

    NotificationJobRepublishService(SubmissionNotificationJobRepository jobs,
                                   NotificationJobPublisher publisher,
                                   PlatformTransactionManager manager, Clock clock) {
        this.jobs = jobs;
        this.publisher = publisher;
        this.clock = clock;
        reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        // 배치 조회와 발행 직전 조회를 분리하여 이전 영속성 컨텍스트의 상태를 재사용하지 않는다.
        reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        reservations = new TransactionTemplate(manager);
        reservations.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        reservations.setTimeout(5);
    }

    public Result republishDue(int limit) {
        if (limit < 1 || limit > 100) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        try {
            LocalDateTime now = LocalDateTime.now(clock);
            List<Long> ids = reads.execute(tx -> jobs.findRepublishCandidates(
                    now, now.minusMinutes(10),
                    PageRequest.of(0, limit)).stream().map(SubmissionNotificationJob::getId).toList());
            int confirmed = 0, failed = 0, skipped = 0;
            for (Long id : ids) {
                // 앞선 발행이 지연되는 동안 기한이 지나거나 상태가 바뀔 수 있어 매번 다시 확인한다.
                var job = reads.execute(tx -> jobs.findById(id).orElse(null));
                if (!eligible(job, LocalDateTime.now(clock))) {
                    skipped++;
                    continue;
                }
                if (reservations.execute(tx -> jobs.reservePublication(id)) != 1) {
                    skipped++;
                    continue;
                }
                try {
                    publisher.publish(id);
                    confirmed++;
                } catch (BusinessException ex) {
                    if (ex.getErrorCode() != ErrorCode.NOTIFICATION_PUBLISH_UNAVAILABLE) throw ex;
                    failed++;
                }
            }
            return new Result(ids.size(), confirmed, failed, skipped);
        } catch (DataAccessException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    private boolean eligible(SubmissionNotificationJob job, LocalDateTime now) {
        if (job == null || job.getWindowEnd().isAfter(now)
                || job.getWindowEnd().plusMinutes(10).isBefore(now)) return false;
        return switch (job.getStatus()) {
            case PENDING, RETRY_WAIT -> job.getNextAttemptAt() != null && !job.getNextAttemptAt().isAfter(now);
            case PROCESSING -> job.getLeaseUntil() != null && !job.getLeaseUntil().isAfter(now);
            default -> false;
        };
    }

    public record Result(int selected, int confirmed, int failed, int skipped) { }
}
