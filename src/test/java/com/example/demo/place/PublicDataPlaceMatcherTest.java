package com.example.demo.place;

import com.example.demo.place.client.PublicDataPlaceClient.Place;
import com.example.demo.place.search.PublicDataPlaceMatcher;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** 동명이점·건물번호·복수 후보·불완전 수집을 단일 장소로 오인하지 않는지 검증한다. */
class PublicDataPlaceMatcherTest {
    Place cafe(String id, String name, String branch, String address) {
        return new Place(id, name, branch, address, new BigDecimal("37.1234567"), new BigDecimal("127.1234567"));
    }

    @Test void matchesPublicRecordWithProvinceAliasAndBranch() {
        var publicPlace = cafe("p1", "예시카페", "강남점", "서울특별시 강남구 테스트로 12");
        assertSame(publicPlace, PublicDataPlaceMatcher.match("예시 카페 강남점", "서울 강남구 테스트로 12",
                List.of(publicPlace), true).orElseThrow());
    }

    @Test void sameNameAtDifferentBuildingDoesNotMatch() {
        var other = cafe("p2", "예시카페", "", "서울 강남구 테스트로 12-1");
        assertTrue(PublicDataPlaceMatcher.match("예시카페", "서울 강남구 테스트로 12", List.of(other), true).isEmpty());
    }

    @Test void neverPicksFirstOfMultipleIdsOrIncompletePages() {
        var first = cafe("p1", "카페", "", "경기도 하남시 테스트로 1");
        var second = cafe("p2", "카페", "", "경기도 하남시 테스트로 1");
        assertTrue(PublicDataPlaceMatcher.match("카페", "경기 하남시 테스트로 1", List.of(first, second), true).isEmpty());
        assertTrue(PublicDataPlaceMatcher.match("카페", "경기 하남시 테스트로 1", List.of(first), false).isEmpty());
    }

    @Test void repeatedIdenticalRecordIsOneCandidateButConflictsAreRejected() {
        var first = cafe("p1", "카페", "", "인천광역시 연수구 테스트로 1");
        assertTrue(PublicDataPlaceMatcher.match("카페", "인천 연수구 테스트로 1", List.of(first, first), true).isPresent());
        var conflicting = new Place(first.bizesId(), first.bizesNm(), first.brchNm(), first.rdnmAdr(),
                BigDecimal.ZERO, first.lon());
        assertTrue(PublicDataPlaceMatcher.match("카페", "인천 연수구 테스트로 1", List.of(first, conflicting), true).isEmpty());
    }

    @Test void missingAddressOrCoordinatesRequiresManualReview() {
        var place = new Place("p1", "카페", "", "서울 테스트로 1", null, null);
        assertTrue(PublicDataPlaceMatcher.match("카페", "서울 테스트로 1", List.of(place), true).isEmpty());
        assertTrue(PublicDataPlaceMatcher.match("카페", "", List.of(), true).isEmpty());
    }
}
