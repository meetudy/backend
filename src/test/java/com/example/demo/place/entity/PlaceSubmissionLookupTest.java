package com.example.demo.place.entity;

import com.example.demo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

/** 자동 조회 결과가 원본·승인을 변경하지 않는지와 상태 전이 경계를 검증한다. */
class PlaceSubmissionLookupTest {
    private PlaceSubmission submission() {
        return PlaceSubmission.anonymousKakao("123", "https://place.map.kakao.com/123")
                .facilities(ReportedPowerLevel.FEW, null, null, null, null).build();
    }

    @Test void matchedCandidateDoesNotApproveOrOverwriteSubmission() {
        var original = submission();
        var lookup = PlaceSubmissionLookup.waiting(original);
        lookup.start();
        lookup.match("PUBLIC123", "후보 카페", "서울시 테스트로 1",
                new BigDecimal("37.1234567"), new BigDecimal("127.1234567"), "202606");
        assertEquals(PlaceLookupStatus.MATCHED, lookup.getStatus());
        assertEquals("PUBLIC123", lookup.getPublicPlaceId());
        assertNull(original.getSubmittedName());
        assertEquals(ReviewStatus.PENDING, original.getStatus());
        assertThrows(BusinessException.class, lookup::fail);
    }

    @Test void noMatchAndFailureHaveDifferentStatesAndNoCandidate() {
        var noMatch = PlaceSubmissionLookup.waiting(submission());
        assertThrows(BusinessException.class, noMatch::needsReview);
        noMatch.start();
        noMatch.needsReview();
        var failed = PlaceSubmissionLookup.waiting(submission());
        failed.start();
        failed.fail();
        assertEquals(PlaceLookupStatus.NEEDS_REVIEW, noMatch.getStatus());
        assertEquals(PlaceLookupStatus.FAILED, failed.getStatus());
        assertNull(noMatch.getPublicPlaceId());
        assertNull(failed.getPublicPlaceId());
    }

    @Test void invalidCandidateDoesNotPartiallyChangeState() {
        var lookup = PlaceSubmissionLookup.waiting(submission());
        lookup.start();
        assertThrows(BusinessException.class, () -> lookup.match("id", "name", "address",
                BigDecimal.valueOf(91), BigDecimal.ZERO, "202613"));
        assertEquals(PlaceLookupStatus.PROCESSING, lookup.getStatus());
        assertNull(lookup.getPublicPlaceId());
    }
}
