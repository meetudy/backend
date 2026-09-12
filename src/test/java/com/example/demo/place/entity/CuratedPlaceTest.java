package com.example.demo.place.entity;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** CuratedPlace의 미확인 기본값과 승인된 시설값·노출 상태 변경을 검증한다. */
class CuratedPlaceTest {

    @Test
    void createWithUnknownFacilitiesAndActivate() {
        LocalDateTime checkedAt = LocalDateTime.of(2026, 9, 1, 12, 0);

        CuratedPlace place = CuratedPlace.createReviewRequired(
                "테스트 카페",
                "서울시 테스트구 테스트로 1",
                BasicSourceType.USER_SUBMISSION,
                "submission:1",
                checkedAt
        );

        assertThat(place.getPlaceType()).isEqualTo(PlaceType.CAFE);
        assertThat(place.getVisibilityStatus()).isEqualTo(PlaceVisibilityStatus.REVIEW_REQUIRED);
        assertThat(place.getPowerLevel()).isEqualTo(PowerLevel.UNKNOWN);
        assertThat(place.getSeatLevel()).isEqualTo(SeatLevel.UNKNOWN);
        assertThat(place.getWifiStatus()).isEqualTo(AvailabilityStatus.UNKNOWN);
        assertThat(place.getReservationStatus()).isEqualTo(AvailabilityStatus.UNKNOWN);
        assertThat(place.getSizeLevel()).isEqualTo(SizeLevel.UNKNOWN);
        assertThat(place.getBasicCheckedAt()).isEqualTo(checkedAt);
        assertThat(place.getPlaceIdentity()).isNotNull();
        assertThat(place.getKakaoPlaceId()).isNull();

        place.updateFacilities(
                PowerLevel.MANY,
                SeatLevel.MEDIUM,
                AvailabilityStatus.AVAILABLE,
                AvailabilityStatus.UNAVAILABLE,
                SizeLevel.MEDIUM
        );
        place.activate();

        assertThat(place.getVisibilityStatus()).isEqualTo(PlaceVisibilityStatus.ACTIVE);
        assertThat(place.getPowerLevel()).isEqualTo(PowerLevel.MANY);
        assertThat(place.getWifiStatus()).isEqualTo(AvailabilityStatus.AVAILABLE);
    }
}
