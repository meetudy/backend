package com.example.demo.place;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.place.client.KakaoLocalClient;
import com.example.demo.place.entity.CuratedPlace;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.service.PlaceSubmissionSearchService;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 실시간 검색의 페이지 경계, 일괄 등록 대조, 외부 실패 변환을 검증한다. */
class PlaceSubmissionSearchTest {
    final KakaoLocalClient client = mock(KakaoLocalClient.class);
    final CuratedPlaceRepository places = mock(CuratedPlaceRepository.class);
    final PlaceSubmissionSearchService service = new PlaceSubmissionSearchService(client, places);

    @Test void matchesRegisteredAndStopsAtPageLimit() {
        var place = new KakaoLocalClient.KakaoPlace("123", "카페", "", "CE7", "카페", "", "지번", "", "", "", "", "");
        when(client.searchCafeKeyword("카페", 3)).thenReturn(new KakaoLocalClient.CategorySearchResponse(
                new KakaoLocalClient.Meta(90, 45, false), List.of(place)));
        var saved = mock(CuratedPlace.class);
        when(saved.getKakaoPlaceId()).thenReturn("123");
        when(saved.getId()).thenReturn(10L);
        when(places.findByKakaoPlaceIdIn(List.of("123"))).thenReturn(List.of(saved));
        var result = service.search(" 카페 ", 3);
        assertFalse(result.hasNext());
        assertTrue(result.places().getFirst().registered());
        assertEquals(10L, result.places().getFirst().curatedPlaceId());
        assertEquals("지번", result.places().getFirst().address());
        verify(places).findByKakaoPlaceIdIn(List.of("123"));
    }

    @Test void emptyResultsNeedNoDatabaseQuery() {
        when(client.searchCafeKeyword("없음", 1)).thenReturn(new KakaoLocalClient.CategorySearchResponse(
                new KakaoLocalClient.Meta(0, 0, true), List.of()));
        assertTrue(service.search("없음", 1).places().isEmpty());
        verifyNoInteractions(places);
    }

    @Test void invalidInputDoesNotCallProvider() {
        assertThrows(BusinessException.class, () -> service.search(" ", 1));
        assertThrows(BusinessException.class, () -> service.search("카페", 4));
        assertThrows(BusinessException.class, () -> service.search("a".repeat(101), 1));
        verifyNoInteractions(client, places);
    }

    @Test void providerFailureBecomesBusinessError() {
        when(client.searchCafeKeyword("카페", 1)).thenThrow(new IllegalStateException());
        assertThrows(BusinessException.class, () -> service.search("카페", 1));
        verifyNoInteractions(places);
    }
}
