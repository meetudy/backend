package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 익명 제안을 접수한다. 관리자 승인·추천 장소 생성은 별도 단계다. */
@Service
public class PlaceSubmissionService {
    private final PlaceSubmissionRepository submissions;
    private final CuratedPlaceRepository places;

    public PlaceSubmissionService(PlaceSubmissionRepository submissions, CuratedPlaceRepository places) {
        this.submissions = submissions;
        this.places = places;
    }

    /** 저장 성공 뒤에만 201을 반환하도록 하나의 트랜잭션에서 접수한다. */
    @Transactional
    public Created submit(Request request) {
        if (request == null) throw new BusinessException(ErrorCode.INVALID_PLACE_SUBMISSION);
        PlaceSubmission submission = PlaceSubmission.anonymousKakao(request.kakaoPlaceId(), request.kakaoPlaceUrl())
                .facilities(request.powerLevel(), request.seatLevel(), request.wifiStatus(),
                        request.reservationStatus(), request.sizeLevel()).build();
        // 공개 여부와 무관하게 등록된 ID는 신규 제안에서 제외한다. 대기 제안은 검사하지 않는다.
        // 승인과의 동시 요청은 향후 승인 트랜잭션에서 재검사/기존 장소 병합으로 해결해야 한다.
        if (places.existsByKakaoPlaceId(request.kakaoPlaceId())) {
            throw new BusinessException(ErrorCode.PLACE_ALREADY_REGISTERED);
        }
        submissions.saveAndFlush(submission);
        // TODO 자동 조회 연결: flush는 커밋이 아니다. 외부 API를 이 트랜잭션에서 기다리지 않는다.
        // 카카오 응답을 영속 큐에 저장하지 않고 처리할 방법부터 확정한다.
        // 현재는 보조 조회 기록 생성/조회 실행을 하지 않는다. 정책 범위는 관련 검토 문서 참고.
        return new Created(submission.getId(), submission.getStatus());
    }

    /** 이름·주소·좌표·심사 상태는 공개 요청에 포함하지 않아 외부 응답을 영속 저장하지 않는다. */
    public record Request(String kakaoPlaceId, String kakaoPlaceUrl,
                          ReportedPowerLevel powerLevel, ReportedSeatLevel seatLevel,
                          ReportedAvailabilityStatus wifiStatus,
                          ReportedAvailabilityStatus reservationStatus, ReportedSizeLevel sizeLevel) {}
    public record Created(Long id, ReviewStatus status) {}
}
