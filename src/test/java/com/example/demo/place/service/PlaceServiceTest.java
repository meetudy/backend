package com.example.demo.place.service;

import com.example.demo.place.entity.*;
import com.example.demo.place.dto.PlaceResponse.*;
import com.example.demo.place.client.KakaoLocalClient.KakaoPlace;
import com.example.demo.place.classifier.PlaceSuitabilityClassifier.Suitability;
import com.example.demo.place.classifier.BrandFacilityHintPolicy.WifiHint;
import com.example.demo.place.collector.KakaoPlaceCollector;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.common.exception.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import java.math.BigDecimal;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 외부 API·DB 없이 설문 우선순위, 출처 병합, 거리 경계, 실패 처리를 검증한다. */
class PlaceServiceTest {
    private final StationSearchCenter.Coordinate center = new StationSearchCenter.Coordinate(BigDecimal.ZERO, BigDecimal.ZERO);
    private final CuratedPlaceNearbyService curated = mock(CuratedPlaceNearbyService.class);
    private final KakaoPlaceCollector collector = mock(KakaoPlaceCollector.class);
    private final StationSearchCenter centers = mock(StationSearchCenter.class);
    private final com.example.demo.place.repository.RatingPlaceRepository identities = mock(com.example.demo.place.repository.RatingPlaceRepository.class);
    private final PlaceService service = new PlaceService(curated, collector, centers, identities);

    @Test void spaceBeatsFacilitiesAndDistance() {
        var spacious = candidate("space", SeatLevel.MANY, PowerLevel.UNKNOWN, AvailabilityStatus.UNKNOWN, 799);
        var powered = candidate("power", SeatLevel.UNKNOWN, PowerLevel.MANY, AvailabilityStatus.AVAILABLE, 1);
        assertThat(List.of(powered, spacious).stream().sorted(PlaceService.ORDER).toList())
                .containsExactly(spacious, powered);
    }

    @Test void facilitiesBeatReservationAndReservationBeatsDistance() {
        var powered = candidate("power", SeatLevel.UNKNOWN, PowerLevel.FEW, AvailabilityStatus.UNKNOWN, 799);
        var reserved = candidate("reserved", SeatLevel.UNKNOWN, PowerLevel.UNKNOWN, AvailabilityStatus.AVAILABLE, 700);
        var close = candidate("close", SeatLevel.UNKNOWN, PowerLevel.UNKNOWN, AvailabilityStatus.UNKNOWN, 1);
        assertThat(List.of(close, reserved, powered).stream().sorted(PlaceService.ORDER).toList())
                .containsExactly(powered, reserved, close);
    }

    @Test void sameIdKeepsCuratedAndSameNameDifferentIdRemains() {
        CuratedPlace place = CuratedPlace.createReviewRequired("카페", null,
                BasicSourceType.DIRECT, null, java.time.LocalDateTime.now());
        org.springframework.test.util.ReflectionTestUtils.setField(place, "id", 42L);
        org.springframework.test.util.ReflectionTestUtils.setField(place.getPlaceIdentity(), "id", 107L);
        org.springframework.test.util.ReflectionTestUtils.setField(place.getPlaceIdentity(), "kakaoPlaceId", "same");
        place.updateFacilities(PowerLevel.MANY, SeatLevel.UNKNOWN, AvailabilityStatus.UNKNOWN,
                AvailabilityStatus.UNKNOWN, SizeLevel.UNKNOWN);
        var result = service.merge(List.of(new CuratedPlaceNearbyService.NearbyPlace(place,100)),
                List.of(live("same","카페","0"),live("other","카페","0"),live("other","카페","0")),center);
        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo(Source.CURATED);
        assertThat(result.getFirst().sourceId()).isEqualTo("42");
        assertThat(result.getFirst().placeId()).isEqualTo(107L);
        assertThat(result.getFirst().powerLevel()).isEqualTo(PowerLevel.MANY);
        assertThat(result.getFirst().facilityStatus()).isEqualTo(FacilityStatus.PARTIAL);
        assertThat(result.getLast().source()).isEqualTo(Source.KAKAO_LIVE);
        assertThat(result.getLast().powerLevel()).isEqualTo(PowerLevel.UNKNOWN);
    }

    @Test void excludesCategoriesAndOutsideRadiusAndDemotesTakeout() {
        String outside = Double.toString(Math.toDegrees(800.1 / 6371000));
        String inside = Double.toString(Math.toDegrees(799.9 / 6371000));
        var result = service.merge(List.of(),List.of(live("take","테이크아웃","0"),
                live("kids","키즈카페","0"),live("far","먼카페",outside),live("near","일반카페",inside)),center);
        assertThat(result).extracting(Candidate::sourceId).containsExactly("near","take");
        assertThat(result.getFirst().straightLineDistanceMeters()).isEqualTo(800);
    }

    @Test void wifiHintDoesNotBecomeVerifiedFacility() {
        var result = service.merge(List.of(),List.of(live("brand","할리스","0")),center).getFirst();
        assertThat(result.wifiHint()).isEqualTo(WifiHint.LIKELY_AVAILABLE);
        assertThat(result.wifiStatus()).isEqualTo(AvailabilityStatus.UNKNOWN);
        assertThat(result.facilityStatus()).isEqualTo(FacilityStatus.UNKNOWN);
    }

    @Test void providerFailureDoesNotReturnPartialSuccess() {
        when(curated.findNearby("역")).thenReturn(List.of());
        when(centers.get("역")).thenReturn(center);
        when(collector.collectByDistance(any())).thenThrow(WebClientResponseException.create(503,"unavailable",null,null,null));
        assertThatThrownBy(() -> service.find("역")).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PLACE_PROVIDER_UNAVAILABLE));
    }

    @Test void unknownStationDoesNotCallProvider() {
        when(curated.findNearby("없는역")).thenThrow(new BusinessException(ErrorCode.STATION_NOT_FOUND));
        assertThatThrownBy(() -> service.find("없는역")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(collector);
    }

    @Test void listJsonExposesCommonIdForCuratedPlaceWithoutKakaoId() throws Exception {
        var place = CuratedPlace.createReviewRequired("자체 카페", null,
                BasicSourceType.DIRECT, null, java.time.LocalDateTime.now());
        org.springframework.test.util.ReflectionTestUtils.setField(place, "id", 7L);
        org.springframework.test.util.ReflectionTestUtils.setField(place.getPlaceIdentity(), "id", 12L);
        when(curated.findNearby("역")).thenReturn(List.of(new CuratedPlaceNearbyService.NearbyPlace(place,100)));
        when(centers.get("역")).thenReturn(center);
        when(collector.collectByDistance(any())).thenReturn(List.of());
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(
                new com.example.demo.place.controller.PlaceController(service)).build();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/stations/역/places"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.places[0].sourceId").value("7"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.places[0].placeId").value(12));
    }

    @Test void externalCandidatesReuseExistingIdentityAndLeaveUnissuedIdentityNull() {
        when(identities.findIdentityIdsByKakaoIds(List.of("101", "202")))
                .thenReturn(java.util.Map.of("101", 500L));
        var result = service.merge(List.of(), List.of(live("101", "등록", "0"),
                live("202", "미발급", "0"), live("101", "등록", "0")), center);
        assertThat(result).extracting(Candidate::sourceId).containsExactly("101", "202");
        assertThat(result).extracting(Candidate::placeId).containsExactly(500L, null);
        verify(identities).findIdentityIdsByKakaoIds(List.of("101", "202"));
        verifyNoMoreInteractions(identities); // 조회로 ID를 만들거나 후보마다 개별 조회하지 않는다.
    }

    private Candidate candidate(String id, SeatLevel seats, PowerLevel power, AvailabilityStatus reservation, int distance) {
        return new Candidate(Source.CURATED,id,null,id,PlaceType.CAFE,BigDecimal.ZERO,BigDecimal.ZERO,
                null,null,distance,FacilityStatus.PARTIAL,power,seats,AvailabilityStatus.UNKNOWN,reservation,
                SizeLevel.UNKNOWN,Suitability.NORMAL,WifiHint.UNKNOWN,null);
    }
    private KakaoPlace live(String id, String name, String latitude) {
        return new KakaoPlace(id,name,"카페","CE7","카페",null,"주소","", "0",latitude,"url","0");
    }
}
