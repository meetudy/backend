package com.example.demo.place.dto;

import com.example.demo.place.entity.*;
import com.example.demo.place.classifier.PlaceSuitabilityClassifier.Suitability;
import com.example.demo.place.classifier.BrandFacilityHintPolicy.WifiHint;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** 자체 장소와 비저장 Kakao 후보를 같은 형식으로 전달한다. 엔티티를 직접 응답하지 않는다. */
public record PlaceResponse(String station, int radiusMeters, List<Candidate> places) {
    public enum Source { CURATED, KAKAO_LIVE }
    public enum FacilityStatus { VERIFIED, PARTIAL, UNKNOWN }

    /** 확인 상태는 정보 범위이며 빈자리·단체 착석·공부 적합성을 보장하지 않는다. */
    public record Candidate(
            Source source, String sourceId, String kakaoPlaceId, String name,
            PlaceType placeType, BigDecimal latitude, BigDecimal longitude,
            String roadAddress, String placeUrl,
            @Schema(description = "역 평균 중심점 기준 직선거리(m), 소수점 올림. 도보 거리 아님")
            int straightLineDistanceMeters,
            FacilityStatus facilityStatus, PowerLevel powerLevel, SeatLevel seatLevel,
            AvailabilityStatus wifiStatus, AvailabilityStatus reservationStatus, SizeLevel sizeLevel,
            Suitability suitability,
            @Schema(description = "브랜드 안내 기반 가능성. 지점별 확인값이 아니며 정렬에 미사용")
            WifiHint wifiHint,
            @Schema(description = "공통 place_identity.id. 상세·별점·도보에 사용. 미발급 외부 후보는 null이며 sourceId와 구분한다")
            Long placeId) {}
}
