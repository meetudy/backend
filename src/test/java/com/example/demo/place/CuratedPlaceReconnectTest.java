package com.example.demo.place;

import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.service.CuratedPlaceStationService;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.subway.engine.StationIndex;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

/** 좌표 보완 시 오래된 연결 제거·유지 연결 거리 갱신·새 연결 추가를 확인한다. */
class CuratedPlaceReconnectTest {
    @Test void replacesOnlyCorrectedPlacesOutdatedLinks() {
        var places=mock(CuratedPlaceRepository.class);
        var links=mock(CuratedPlaceStationRepository.class);
        var stations=mock(StationIndex.class);
        var centers=mock(StationSearchCenter.class);
        var place=mock(CuratedPlace.class);
        when(place.getId()).thenReturn(9L);
        when(place.getLatitude()).thenReturn(new BigDecimal("37.5"));
        when(place.getLongitude()).thenReturn(new BigDecimal("127.0"));
        when(stations.names()).thenReturn(List.of("유지","신규","제거"));
        var near=new StationSearchCenter.Coordinate(new BigDecimal("37.5"),new BigDecimal("127.0"));
        when(centers.get("유지")).thenReturn(near);
        when(centers.get("신규")).thenReturn(near);
        when(centers.get("제거")).thenReturn(new StationSearchCenter.Coordinate(new BigDecimal("38.5"),new BigDecimal("127.0")));
        var retained=CuratedPlaceStation.link(place,"유지",500);
        var removed=CuratedPlaceStation.link(place,"제거",700);
        when(links.findByIdCuratedPlaceId(9L)).thenReturn(List.of(retained,removed));
        new CuratedPlaceStationService(places,links,stations,centers).reconnect(place);
        assertThat(retained.getStraightLineDistanceMeters()).isZero();
        verify(links).save(argThat(l->l.getStationName().equals("신규") && l.getCuratedPlace()==place));
        verify(links).deleteAll(argThat(rows->{var list=new java.util.ArrayList<CuratedPlaceStation>();rows.forEach(list::add);return list.equals(List.of(removed));}));
        verifyNoInteractions(places);
    }
}
