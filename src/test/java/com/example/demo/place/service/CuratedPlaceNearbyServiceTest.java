package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.CuratedPlace;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.subway.engine.StationIndex;
import com.example.demo.subway.engine.SubwayGraph;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 저장 연결 없이도 거리 경계·정렬·여러 역 포함·잘못된 역의 조기 차단을 보존한다. */
class CuratedPlaceNearbyServiceTest {
    private final CuratedPlaceRepository places = mock(CuratedPlaceRepository.class);
    private final SubwayGraph graph = SubwayGraph.builder().addNode(1,"가까운역","1")
            .addNode(2,"다른역","2").build();
    private final StationIndex stations = StationIndex.of(graph);
    private final StationSearchCenter centers = StationSearchCenter.build(graph,stations,Map.of(
            1,new StationSearchCenter.Coordinate(BigDecimal.ZERO,BigDecimal.ZERO),
            2,new StationSearchCenter.Coordinate(BigDecimal.ZERO,new BigDecimal("0.001"))));
    private final CuratedPlaceNearbyService service = new CuratedPlaceNearbyService(places,stations,centers);

    @Test void distanceUsesSameCeilingBoundary() {
        assertThat(PlaceDistance.meters(0,0,0,0)).isZero();
        assertThat(PlaceDistance.meters(0,0,1,0)).isEqualTo(111195);
        assertThat(PlaceDistance.meters(0,0,Math.toDegrees(799.9/6371000),0)).isEqualTo(800);
        assertThat(PlaceDistance.meters(0,0,Math.toDegrees(800.1/6371000),0)).isEqualTo(801);
    }

    @Test void excludesOutsideAndKeepsDistanceThenIdOrdering() {
        var edge = place(4,799.9);
        var outside = place(5,800.1);
        var second = place(2,10);
        var first = place(1,10);
        when(places.findActiveWithCoordinates()).thenReturn(List.of(outside,edge,second,first));
        var result = service.findNearby("가까운역");
        assertThat(result).extracting(p -> p.place().getId()).containsExactly(1L,2L,4L);
        assertThat(result).extracting(CuratedPlaceNearbyService.NearbyPlace::distanceMeters)
                .containsExactly(10,10,800);
    }

    @Test void placeMayAppearAtEveryStationWithinRadius() {
        var p = place(1,0);
        when(places.findActiveWithCoordinates()).thenReturn(List.of(p));
        assertThat(service.findNearby("가까운역")).extracting(CuratedPlaceNearbyService.NearbyPlace::place).containsExactly(p);
        assertThat(service.findNearby("다른역")).extracting(CuratedPlaceNearbyService.NearbyPlace::place).containsExactly(p);
    }

    @Test void unknownStationFailsBeforeDatabaseAccess() {
        for (String name : new String[]{null,"","없는역"," 가까운역 "}) {
            assertThatThrownBy(() -> service.findNearby(name)).isInstanceOfSatisfying(BusinessException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.STATION_NOT_FOUND));
        }
        verifyNoInteractions(places);
    }

    private CuratedPlace place(long id,double meters) {
        var p=mock(CuratedPlace.class);
        when(p.getId()).thenReturn(id);
        when(p.getLatitude()).thenReturn(BigDecimal.valueOf(Math.toDegrees(meters/6371000)));
        when(p.getLongitude()).thenReturn(BigDecimal.ZERO);
        return p;
    }
}
