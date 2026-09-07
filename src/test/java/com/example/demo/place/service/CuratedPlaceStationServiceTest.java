package com.example.demo.place.service;

import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.subway.engine.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** DB 없이 거리 경계와 낡은 연결 제거·중복 방지를 검증한다. */
class CuratedPlaceStationServiceTest {
    @Test void distanceBoundaries() {
        assertThat(CuratedPlaceStationService.distanceMeters(0,0,0,0)).isZero();
        assertThat(CuratedPlaceStationService.distanceMeters(0,0,1,0)).isEqualTo(111195);
        double inside = Math.toDegrees(799.9 / 6371000);
        double outside = Math.toDegrees(800.1 / 6371000);
        assertThat(CuratedPlaceStationService.distanceMeters(0,0,inside,0)).isEqualTo(800);
        assertThat(CuratedPlaceStationService.distanceMeters(0,0,outside,0)).isEqualTo(801);
    }

    @Test void updatesExistingLinkAndRemovesStaleLinkWithoutDuplicateInsert() {
        var places = mock(CuratedPlaceRepository.class);
        var links = mock(CuratedPlaceStationRepository.class);
        var place = mock(CuratedPlace.class);
        when(place.getId()).thenReturn(1L);
        when(place.getLatitude()).thenReturn(BigDecimal.ZERO);
        when(place.getLongitude()).thenReturn(BigDecimal.ZERO);
        var graph = SubwayGraph.builder().addNode(1,"가까운역","1").addNode(2,"먼역","2").build();
        var index = StationIndex.of(graph);
        var centers = StationSearchCenter.build(graph,index,Map.of(
                1,new StationSearchCenter.Coordinate(BigDecimal.ZERO,BigDecimal.ZERO),
                2,new StationSearchCenter.Coordinate(BigDecimal.ONE,BigDecimal.ONE)));
        var old = CuratedPlaceStation.link(place,"가까운역",500);
        var stale = CuratedPlaceStation.link(place,"먼역",700);
        when(links.findAll()).thenReturn(List.of(old,stale));
        when(places.findByVisibilityStatusAndLatitudeIsNotNullAndLongitudeIsNotNull(PlaceVisibilityStatus.ACTIVE))
                .thenReturn(List.of(place));
        var service = new CuratedPlaceStationService(places,links,index,centers);
        assertThat(service.rebuildAll()).isEqualTo(1);
        assertThat(old.getStraightLineDistanceMeters()).isZero();
        verify(links).deleteAll(argThat(values -> {
            var list = new java.util.ArrayList<CuratedPlaceStation>();
            values.forEach(list::add);
            return list.equals(List.of(stale));
        }));
        verify(links).saveAll(List.of());
        assertThatThrownBy(() -> service.findNearby("없는역"))
                .isInstanceOf(com.example.demo.common.exception.BusinessException.class);
    }
}
