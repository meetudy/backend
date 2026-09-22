package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.client.KakaoLocalClient.KakaoPlace;
import com.example.demo.place.client.KakaoLocalClient.SearchCircle;
import com.example.demo.place.collector.KakaoPlaceCollector;
import com.example.demo.place.search.StationSearchCenter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 실제 외부 호출 없이 ID 일치·검색 범위·입력/제공처 오류의 구분을 검증한다. */
class ExternalPlaceResolverTest {
    private final KakaoPlaceCollector collector = mock(KakaoPlaceCollector.class);
    private final StationSearchCenter centers = mock(StationSearchCenter.class);
    private final ExternalPlaceResolver resolver = new ExternalPlaceResolver(collector, centers);

    @BeforeEach
    void center() {
        when(centers.get("강남")).thenReturn(new StationSearchCenter.Coordinate(
                new BigDecimal("37.5"), new BigDecimal("127.0")));
    }

    @Test
    void selectsExactIdNotFirstOrSameNameAndUsesServerCoordinates() {
        when(collector.collectByDistance(any())).thenReturn(List.of(
                place("11", "127.001", "37.5", "다른 주소"),
                place("12", "127.002", "37.5", "선택 주소")));
        var result = resolver.resolve(" 강남 ", "12");
        assertEquals("12", result.kakaoPlaceId());
        assertEquals("선택 주소", result.address());
        assertEquals(new BigDecimal("127.002"), result.longitude());
        assertEquals(new BigDecimal("37.5"), result.latitude());
        assertEquals("https://place.map.kakao.com/12", result.placeUrl());
        verify(collector).collectByDistance(new SearchCircle(127.0, 37.5, 800));
    }

    @Test
    void fallsBackToLandLotAddress() {
        when(collector.collectByDistance(any())).thenReturn(List.of(place("12", "127", "37.5", " ")));
        assertEquals("지번주소", resolver.resolve("강남", "12").address());
    }

    @Test
    void absentIdDoesNotSelectSimilarlyNamedPlace() {
        when(collector.collectByDistance(any())).thenReturn(List.of(place("11", "127", "37.5", "주소")));
        error(ErrorCode.PLACE_NOT_IN_SEARCH_RESULTS, () -> resolver.resolve("강남", "12"));
    }

    @Test
    void emptySearchIsNotProviderFailure() {
        when(collector.collectByDistance(any())).thenReturn(List.of());
        error(ErrorCode.PLACE_NOT_IN_SEARCH_RESULTS, () -> resolver.resolve("강남", "12"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "0", "-1", "12x", "123456789012345678901234567890123" + "45"})
    void invalidIdDoesNotCallProvider(String id) {
        error(ErrorCode.INVALID_PARAMETER, () -> resolver.resolve("강남", id));
        verifyNoInteractions(collector);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void missingStationDoesNotCallProvider(String station) {
        error(ErrorCode.INVALID_PARAMETER, () -> resolver.resolve(station, "12"));
        verifyNoInteractions(collector);
    }

    @Test
    void unknownStationDoesNotCallProvider() {
        when(centers.get("없는역")).thenThrow(new IllegalArgumentException());
        error(ErrorCode.STATION_NOT_FOUND, () -> resolver.resolve("없는역", "12"));
        verifyNoInteractions(collector);
    }

    @Test
    void providerTimeoutIsNotMissingPlaceAndIsNotRetriedAutomatically() {
        when(collector.collectByDistance(any())).thenThrow(new RuntimeException("simulated timeout"));
        error(ErrorCode.PLACE_PROVIDER_UNAVAILABLE, () -> resolver.resolve("강남", "12"));
        verify(collector, times(1)).collectByDistance(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"NaN", "Infinity", "91", "-91"})
    void rejectsMalformedLatitude(String latitude) {
        when(collector.collectByDistance(any())).thenReturn(List.of(place("12", "127", latitude, "주소")));
        error(ErrorCode.PLACE_PROVIDER_UNAVAILABLE, () -> resolver.resolve("강남", "12"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"NaN", "181", "-181"})
    void rejectsMalformedLongitude(String longitude) {
        when(collector.collectByDistance(any())).thenReturn(List.of(place("12", longitude, "37.5", "주소")));
        error(ErrorCode.PLACE_PROVIDER_UNAVAILABLE, () -> resolver.resolve("강남", "12"));
    }

    @Test
    void rejectsOutsideRadiusEvenWhenIdMatches() {
        when(collector.collectByDistance(any())).thenReturn(List.of(place("12", "128", "37.5", "주소")));
        error(ErrorCode.PLACE_NOT_IN_SEARCH_RESULTS, () -> resolver.resolve("강남", "12"));
    }

    @Test
    void malformedResponseIsProviderFailure() {
        when(collector.collectByDistance(any())).thenReturn(null);
        error(ErrorCode.PLACE_PROVIDER_UNAVAILABLE, () -> resolver.resolve("강남", "12"));
    }

    private KakaoPlace place(String id, String x, String y, String road) {
        return new KakaoPlace(id, "같은 이름", "카페", "CE7", "카페", null,
                "지번주소", road, x, y, "unused", "0");
    }

    private void error(ErrorCode code, Runnable action) {
        var exception = assertThrows(BusinessException.class, action::run);
        assertEquals(code, exception.getErrorCode());
    }
}
