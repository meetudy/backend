package com.example.demo.notification;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 역할: 알림 작업 저장 및 재발행 후보 조회.
 * 후보 조회는 실행권 획득이 아니다. 실행 주인은 acquireExecution의 갱신 결과로 정한다.
 * 같은 종료 시각의 동시 저장은 DB UNIQUE가 최종 판정한다.
 */
public interface SubmissionNotificationJobRepository extends JpaRepository<SubmissionNotificationJob, Long> {
    /** 전송 전에 발행 예약을 커밋한다. 프로세스가 죽어도 2분 뒤 다시 시도할 수 있다. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE submission_notification_job
            SET publish_not_before=TIMESTAMPADD(SECOND,120,TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6)))
            WHERE id=:id
              AND (publish_not_before IS NULL OR publish_not_before<=TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6)))
              AND window_end<=TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))
              AND window_end>=TIMESTAMPADD(MINUTE,-10,TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6)))
              AND ((status IN ('PENDING','RETRY_WAIT') AND next_attempt_at<=TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6)))
                   OR (status='PROCESSING' AND lease_until<=TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))))
            """, nativeQuery=true)
    int reservePublication(@org.springframework.data.repository.query.Param("id") long id);
    @org.springframework.data.jpa.repository.Query(value = "SELECT activated_at FROM submission_notification_activation WHERE id=1", nativeQuery = true)
    Optional<LocalDateTime> activationTime();

    /** 작업 완료와 같은 트랜잭션에서, 전송 시 선택한 ID만 기록한다. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(value = "UPDATE place_submission SET notification_job_id=:job WHERE id=:submission AND notification_job_id IS NULL", nativeQuery = true)
    int recordDelivered(@org.springframework.data.repository.query.Param("submission") long submissionId,
                         @org.springframework.data.repository.query.Param("job") long jobId);
    /** 전송 시작 전에 실행 주인과 남은 10초를 확인하고 시도 횟수를 기록한다. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE submission_notification_job SET attempt_count = attempt_count + 1
            WHERE id = :id AND status = 'PROCESSING' AND execution_token = :token
              AND lease_until > TIMESTAMPADD(SECOND, 10, TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6)))
              AND window_end >= TIMESTAMPADD(MINUTE, -10, TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6)))
            """, nativeQuery = true)
    int beginAttempt(@org.springframework.data.repository.query.Param("id") long id,
                     @org.springframework.data.repository.query.Param("token") String token);

    /** DB 시각을 한국 로컬 시각으로 변환한다. 서버별 시계 차이로 실행권을 조기에 회수하지 않는다. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE submission_notification_job
            SET status = 'PROCESSING', execution_token = :token,
                lease_until = TIMESTAMPADD(SECOND, 60, TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6))),
                next_attempt_at = NULL
            WHERE id = :id
              AND window_end <= TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6))
              AND window_end >= TIMESTAMPADD(MINUTE, -10, TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6)))
              AND (
                (status IN ('PENDING', 'RETRY_WAIT')
                 AND next_attempt_at <= TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6)))
                OR (status = 'PROCESSING' AND lease_until <= TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6)))
              )
            """, nativeQuery = true)
    int acquireExecution(@org.springframework.data.repository.query.Param("id") long id,
                         @org.springframework.data.repository.query.Param("token") String token);

    /** 현재 실행 토큰과 만료 시각이 모두 유효한 소비자만 완료를 기록한다. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE submission_notification_job
            SET status = :status, execution_token = NULL, lease_until = NULL, next_attempt_at = NULL
            WHERE id = :id AND status = 'PROCESSING' AND execution_token = :token
              AND lease_until > TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6))
            """, nativeQuery = true)
    int completeExecution(@org.springframework.data.repository.query.Param("id") long id,
                          @org.springframework.data.repository.query.Param("token") String token,
                          @org.springframework.data.repository.query.Param("status") String status);

    /** 유효한 실행 주인만 실패를 기록한다. 다음 시도가 기한을 넘으면 FAILED로 보존한다. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE submission_notification_job
            SET status = CASE WHEN TIMESTAMPADD(SECOND, :delay, TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6)))
                                   <= TIMESTAMPADD(MINUTE, 10, window_end) THEN 'RETRY_WAIT' ELSE 'FAILED' END,
                next_attempt_at = CASE WHEN TIMESTAMPADD(SECOND, :delay, TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6)))
                                   <= TIMESTAMPADD(MINUTE, 10, window_end)
                                   THEN TIMESTAMPADD(SECOND, :delay, TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6))) ELSE NULL END,
                execution_token = NULL, lease_until = NULL
            WHERE id = :id AND status = 'PROCESSING' AND execution_token = :token
              AND lease_until > TIMESTAMPADD(HOUR, 9, UTC_TIMESTAMP(6))
            """, nativeQuery = true)
    int failExecution(@org.springframework.data.repository.query.Param("id") long id,
                      @org.springframework.data.repository.query.Param("token") String token,
                      @org.springframework.data.repository.query.Param("delay") int delaySeconds);

    /** 재시도 시각이 됐거나 실행권이 만료된 후보. 최종 실행권 판단은 acquireExecution이 한다. */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT * FROM submission_notification_job
            WHERE ((status IN ('PENDING', 'RETRY_WAIT') AND next_attempt_at <= :now)
                   OR (status = 'PROCESSING' AND lease_until <= :now))
              AND (publish_not_before IS NULL OR publish_not_before <= :now)
              AND window_end >= :cutoff AND window_end <= :now
            ORDER BY COALESCE(next_attempt_at, lease_until), id
            """, nativeQuery = true)
    List<SubmissionNotificationJob> findRepublishCandidates(
            @org.springframework.data.repository.query.Param("now") LocalDateTime now,
            @org.springframework.data.repository.query.Param("cutoff") LocalDateTime cutoff,
            Pageable pageable);

    Optional<SubmissionNotificationJob> findByWindowEnd(LocalDateTime windowEnd);

    // 첫 페이지를 제한된 크기로 반복 조회할 수 있도록 Pageable을 받는다.
    List<SubmissionNotificationJob> findByStatusInAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc(
            Collection<SubmissionNotificationJob.Status> statuses, LocalDateTime now, Pageable pageable);
}
