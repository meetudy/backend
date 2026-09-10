package com.example.demo.place.repository;

import com.example.demo.place.entity.PlaceSubmission;
import org.springframework.data.jpa.repository.JpaRepository;

/** 승인 전 제안 원본을 저장한다. 같은 카카오 ID의 대기 제안은 여러 건 허용한다. */
public interface PlaceSubmissionRepository extends JpaRepository<PlaceSubmission, Long> {}
