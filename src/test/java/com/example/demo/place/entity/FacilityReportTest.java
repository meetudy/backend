package com.example.demo.place.entity;

import com.example.demo.admin.entity.Admin;
import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** FacilityReport의 부분값 병합, 반려 무변경, 단방향 상태 전이를 검증한다. */
class FacilityReportTest {

    @Test
    void approveMergesOnlyReportedValues() {
        CuratedPlace place = placeWithKnownValues();
        Admin reviewer = Admin.create("operator", "hash", "운영자");
        FacilityReport report = FacilityReport.anonymous(place)
                .facilities(null, ReportedSeatLevel.MANY, null,
                        ReportedAvailabilityStatus.AVAILABLE, null)
                .build();

        report.approve(reviewer);

        assertThat(report.getStatus()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(report.getReviewedByAdmin()).isSameAs(reviewer);
        assertThat(place.getPowerLevel()).isEqualTo(PowerLevel.FEW);
        assertThat(place.getSeatLevel()).isEqualTo(SeatLevel.MANY);
        assertThat(place.getWifiStatus()).isEqualTo(AvailabilityStatus.AVAILABLE);
        assertThat(place.getReservationStatus()).isEqualTo(AvailabilityStatus.AVAILABLE);
        assertThat(place.getSizeLevel()).isEqualTo(SizeLevel.SMALL);
    }

    @Test
    void rejectDoesNotChangeCuratedValues() {
        CuratedPlace place = placeWithKnownValues();
        Admin reviewer = Admin.create("operator", "hash", "운영자");
        FacilityReport report = FacilityReport.anonymous(place)
                .facilities(ReportedPowerLevel.MANY, null, null, null, null)
                .build();

        report.reject(reviewer, "근거 부족");

        assertThat(report.getStatus()).isEqualTo(ReviewStatus.REJECTED);
        assertThat(report.getRejectionReason()).isEqualTo("근거 부족");
        assertThat(place.getPowerLevel()).isEqualTo(PowerLevel.FEW);
    }

    @Test
    void requiresPlaceFacilityAndSystemEvidence() {
        assertInvalid(() -> FacilityReport.anonymous(null)
                .facilities(ReportedPowerLevel.FEW, null, null, null, null)
                .build());
        assertInvalid(() -> FacilityReport.anonymous(placeWithKnownValues()).build());
        assertInvalid(() -> FacilityReport.system(placeWithKnownValues(), null, null)
                .facilities(null, ReportedSeatLevel.MEDIUM, null, null, null)
                .build());
    }

    @Test
    void cannotReviewTwice() {
        CuratedPlace place = placeWithKnownValues();
        Admin reviewer = Admin.create("operator", "hash", "운영자");
        FacilityReport report = FacilityReport.anonymous(place)
                .facilities(null, null, ReportedAvailabilityStatus.AVAILABLE, null, null)
                .build();
        report.approve(reviewer);

        assertThatThrownBy(() -> report.reject(reviewer, "재처리"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode())
                        .isEqualTo(ErrorCode.FACILITY_REPORT_ALREADY_REVIEWED));
    }

    private static CuratedPlace placeWithKnownValues() {
        CuratedPlace place = CuratedPlace.createReviewRequired(
                "테스트 카페",
                "서울시 테스트로 1",
                BasicSourceType.DIRECT,
                null,
                LocalDateTime.of(2026, 9, 1, 12, 0)
        );
        place.updateFacilities(
                PowerLevel.FEW,
                SeatLevel.MEDIUM,
                AvailabilityStatus.AVAILABLE,
                AvailabilityStatus.UNAVAILABLE,
                SizeLevel.SMALL
        );
        return place;
    }

    private static void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_FACILITY_REPORT));
    }
}
