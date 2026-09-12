package com.example.demo.place.repository;

import com.example.demo.place.entity.PlaceSubmissionLookup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;

/** 제안당 하나인 자동 조회 기록을 저장한다. 상태 변경 시에만 잠그고 외부 통신 전에 트랜잭션을 끝낸다. */
public interface PlaceSubmissionLookupRepository extends JpaRepository<PlaceSubmissionLookup, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from PlaceSubmissionLookup l where l.submissionId = :id")
    Optional<PlaceSubmissionLookup> findForUpdate(@Param("id") Long id);
}
