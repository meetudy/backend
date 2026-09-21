package com.example.demo.place.repository;

import com.example.demo.place.entity.PlaceSubmission;
import org.springframework.data.jpa.repository.JpaRepository;

/** 승인 전 제안 원본을 저장한다. 같은 카카오 ID의 대기 제안은 여러 건 허용한다. */
public interface PlaceSubmissionRepository extends JpaRepository<PlaceSubmission, Long> {
    @org.springframework.data.jpa.repository.Query(value = "SELECT TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))", nativeQuery = true)
    java.time.LocalDateTime currentDatabaseTime();

    /** 마지막 완료 시각으로 하한을 전진시키지 않는다. 늦게 커밋된 미통지 제보도 다시 찾는다. */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT s.id FROM place_submission s
            WHERE s.submitter_type='ANONYMOUS' AND s.submission_status='PENDING'
              AND s.created_at >= :activation AND s.created_at < :end
              AND NOT EXISTS (SELECT 1 FROM submission_notification_receipt r WHERE r.submission_id=s.id)
            ORDER BY s.id
            """, nativeQuery = true)
    java.util.List<Long> findUnnotifiedSubmissionIds(
            @org.springframework.data.repository.query.Param("activation") java.time.LocalDateTime activation,
            @org.springframework.data.repository.query.Param("end") java.time.LocalDateTime end);
    /** 알림 집계: 활성화 이후 범위의 익명·검토 대기만 센다. 시작 포함, 종료 제외. */
    long countBySubmitterTypeAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            com.example.demo.place.entity.SubmitterType submitterType,
            com.example.demo.place.entity.ReviewStatus status,
            java.time.LocalDateTime start, java.time.LocalDateTime end);
    org.springframework.data.domain.Page<PlaceSubmission> findByStatus(
            com.example.demo.place.entity.ReviewStatus status, org.springframework.data.domain.Pageable pageable);
    /** 심사 트랜잭션이 끝날 때까지 같은 제안의 다른 심사를 대기시킨다. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select s from PlaceSubmission s where s.id = :id")
    java.util.Optional<PlaceSubmission> findForReview(@org.springframework.data.repository.query.Param("id") Long id);
}
