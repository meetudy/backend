package com.example.demo.notification;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 역할: 제보 알림의 집계 범위와 처리 상태를 보관한다.
 * 큐에 발행해도 PENDING을 유지한다. 발행 확인은 Slack 전송 성공이 아니다.
 * 실행권 획득·완료는 Repository의 조건부 UPDATE로 처리한다.
 */
@Entity
@Table(name = "submission_notification_job")
public class SubmissionNotificationJob {
    public enum Status { PENDING, RETRY_WAIT, PROCESSING, SUCCEEDED, FAILED, EMPTY }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "window_start", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime windowStart;

    @Column(name = "window_end", nullable = false, unique = true, columnDefinition = "DATETIME(6)")
    private LocalDateTime windowEnd;

    // 순번이 아닌 이름을 저장한다. MySQL native ENUM 대신 마이그레이션의 VARCHAR와 맞춘다.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "VARCHAR(20)")
    private Status status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime nextAttemptAt;

    @Column(name = "execution_token", length = 36)
    private String executionToken;

    @Column(name = "lease_until", columnDefinition = "DATETIME(6)")
    private LocalDateTime leaseUntil;

    @Column(name = "publish_not_before", columnDefinition = "DATETIME(6)")
    private LocalDateTime publishNotBefore;

    protected SubmissionNotificationJob() { }

    public static SubmissionNotificationJob pending(LocalDateTime start, LocalDateTime end) {
        // DB가 보존하지 못하는 나노초를 거부하여 메모리와 저장 범위가 달라지지 않게 한다.
        if (start == null || end == null || !start.isBefore(end)
                || start.getNano() % 1_000 != 0 || end.getNano() % 1_000 != 0) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        var job = new SubmissionNotificationJob();
        job.windowStart = start;
        job.windowEnd = end;
        job.status = Status.PENDING;
        job.nextAttemptAt = end;
        return job;
    }

    public Long getId() { return id; }
    public LocalDateTime getWindowStart() { return windowStart; }
    public LocalDateTime getWindowEnd() { return windowEnd; }
    public Status getStatus() { return status; }
    public int getAttemptCount() { return attemptCount; }
    public LocalDateTime getNextAttemptAt() { return nextAttemptAt; }
    public String getExecutionToken() { return executionToken; }
    public LocalDateTime getLeaseUntil() { return leaseUntil; }
}
