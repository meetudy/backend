package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.example.demo.place.repository.PlaceSubmissionLookupRepository;

/** 익명 제안을 접수한다. 관리자 승인·추천 장소 생성은 별도 단계다. */
@Service
public class PlaceSubmissionService {
    private final PlaceSubmissionRepository submissions;
    private final CuratedPlaceRepository places;
    private final PlaceSubmissionLookupRepository lookups;
    private final PlaceSubmissionLookupService lookupService;
    private final TransactionTemplate receipt;

    public PlaceSubmissionService(PlaceSubmissionRepository submissions, CuratedPlaceRepository places,
            PlaceSubmissionLookupRepository lookups, PlaceSubmissionLookupService lookupService,
            PlatformTransactionManager transactions) {
        this.submissions = submissions;
        this.places = places;
        this.lookups = lookups;
        this.lookupService = lookupService;
        this.receipt = new TransactionTemplate(transactions);
        this.receipt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** 접수 커밋 후 외부 비교를 실행한다. 호출자 트랜잭션도 외부 통신 중에는 중단한다. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Created submit(Request request) {
        if (request == null) throw new BusinessException(ErrorCode.INVALID_PLACE_SUBMISSION);
        Created created = receipt.execute(status -> saveReceipt(request));
        // execute가 반환됐으면 flush뿐 아니라 커밋까지 성공했다. 이후 실패는 접수를 취소하지 않는다.
        try {
            lookupService.process(created.id(), request.comparison());
        } catch (RuntimeException error) {
            // DB 장애로 결과조차 기록 못 한 경우 WAITING/PROCESSING이 남는다. 원문·예외 cause는 로깅하지 않는다.
            org.slf4j.LoggerFactory.getLogger(PlaceSubmissionService.class)
                    .warn("Lookup not completed for submission {}", created.id());
        }
        return created;
    }

    private Created saveReceipt(Request request) {
        PlaceSubmission submission = PlaceSubmission.anonymousKakao(request.kakaoPlaceId(), request.kakaoPlaceUrl())
                .facilities(request.powerLevel(), request.seatLevel(), request.wifiStatus(),
                        request.reservationStatus(), request.sizeLevel()).build();
        // 공개 여부와 무관하게 등록된 ID는 신규 제안에서 제외한다. 대기 제안은 검사하지 않는다.
        // 승인과의 동시 요청은 향후 승인 트랜잭션에서 재검사/기존 장소 병합으로 해결해야 한다.
        if (places.existsByKakaoPlaceId(request.kakaoPlaceId())) {
            throw new BusinessException(ErrorCode.PLACE_ALREADY_REGISTERED);
        }
        submissions.saveAndFlush(submission);
        lookups.saveAndFlush(PlaceSubmissionLookup.waiting(submission));
        return new Created(submission.getId(), submission.getStatus());
    }

    /** comparison은 일시적 비교 입력이다. 엔티티에 복사하거나 요청 본문을 로그에 기록하지 않는다. */
    public record Request(String kakaoPlaceId, String kakaoPlaceUrl,
                          ReportedPowerLevel powerLevel, ReportedSeatLevel seatLevel,
                          ReportedAvailabilityStatus wifiStatus,
                          ReportedAvailabilityStatus reservationStatus, ReportedSizeLevel sizeLevel,
                          PlaceSubmissionLookupService.Comparison comparison) {
        public Request(String id, String url, ReportedPowerLevel power, ReportedSeatLevel seat,
                       ReportedAvailabilityStatus wifi, ReportedAvailabilityStatus reservation, ReportedSizeLevel size) {
            this(id, url, power, seat, wifi, reservation, size, null);
        }
        @Override public String toString() { return "PlaceSubmissionRequest[redacted]"; }
    }
    public record Created(Long id, ReviewStatus status) {}
}
