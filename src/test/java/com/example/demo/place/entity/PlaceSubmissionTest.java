package com.example.demo.place.entity;

import com.example.demo.admin.entity.Admin;
import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** PlaceSubmission의 생성 경계와 PENDING에서 승인·반려로만 가는 상태 전이를 검증한다. */
class PlaceSubmissionTest {

    @Test
    void anonymousSubmissionStartsPendingWithoutAccount() {
        PlaceSubmission submission = PlaceSubmission.anonymous("테스트 카페", "서울시 테스트로 1")
                .facilities(
                        ReportedPowerLevel.MANY,
                        null,
                        ReportedAvailabilityStatus.AVAILABLE,
                        null,
                        null
                )
                .build();

        assertThat(submission.getSubmitterType()).isEqualTo(SubmitterType.ANONYMOUS);
        assertThat(submission.getStatus()).isEqualTo(ReviewStatus.PENDING);
        assertThat(submission.getSourceType()).isNull();
        assertThat(submission.getResolvedCuratedPlace()).isNull();
        assertThat(submission.getReviewedByAdmin()).isNull();
        assertThat(submission.getReviewedAt()).isNull();
        assertThat(submission.getRejectionReason()).isNull();
    }

    @Test
    void systemSubmissionRequiresSourceAndEvidence() {
        assertInvalid(() -> PlaceSubmission.system(
                        "테스트 카페",
                        "서울시 테스트로 1",
                        null,
                        null
                )
                .facilities(ReportedPowerLevel.FEW, null, null, null, null)
                .build());
    }

    @Test
    void submissionRequiresFacilityAndCoordinatePair() {
        assertInvalid(() -> PlaceSubmission.anonymous("테스트 카페", "서울시 테스트로 1").build());

        assertInvalid(() -> PlaceSubmission.anonymous("테스트 카페", "서울시 테스트로 1")
                .coordinates(new BigDecimal("37.5665000"), null)
                .facilities(null, ReportedSeatLevel.MEDIUM, null, null, null)
                .build());
    }

    @Test
    void approveStoresReviewerAndResolvedPlaceOnlyOnce() {
        PlaceSubmission submission = validSubmission();
        Admin reviewer = Admin.create("operator", "hash", "운영자");
        CuratedPlace resolvedPlace = CuratedPlace.createReviewRequired(
                "테스트 카페",
                "서울시 테스트로 1",
                BasicSourceType.USER_SUBMISSION,
                "submission:1",
                LocalDateTime.of(2026, 9, 1, 12, 0)
        );

        submission.approve(reviewer, resolvedPlace);

        assertThat(submission.getStatus()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(submission.getReviewedByAdmin()).isSameAs(reviewer);
        assertThat(submission.getResolvedCuratedPlace()).isSameAs(resolvedPlace);
        assertThat(submission.getReviewedAt()).isNotNull();
        assertThat(submission.getRejectionReason()).isNull();

        assertThatThrownBy(() -> submission.reject(reviewer, "다시 처리"))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode())
                        .isEqualTo(ErrorCode.PLACE_SUBMISSION_ALREADY_REVIEWED));
    }

    @Test
    void rejectRequiresReasonAndDoesNotResolvePlace() {
        PlaceSubmission submission = validSubmission();
        Admin reviewer = Admin.create("operator", "hash", "운영자");

        assertInvalid(() -> submission.reject(reviewer, " "));

        submission.reject(reviewer, "스터디 시설 근거 부족");

        assertThat(submission.getStatus()).isEqualTo(ReviewStatus.REJECTED);
        assertThat(submission.getReviewedByAdmin()).isSameAs(reviewer);
        assertThat(submission.getResolvedCuratedPlace()).isNull();
        assertThat(submission.getRejectionReason()).isEqualTo("스터디 시설 근거 부족");
    }

    private static PlaceSubmission validSubmission() {
        return PlaceSubmission.anonymous("테스트 카페", "서울시 테스트로 1")
                .facilities(null, ReportedSeatLevel.MANY, null, null, null)
                .build();
    }

    private static void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_PLACE_SUBMISSION));
    }
}
