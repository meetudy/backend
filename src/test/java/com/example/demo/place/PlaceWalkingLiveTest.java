package com.example.demo.place;

import com.example.demo.common.exception.GlobalExceptionHandler;
import com.example.demo.place.client.*;
import com.example.demo.place.collector.KakaoPlaceCollector;
import com.example.demo.place.controller.PlaceWalkingController;
import com.example.demo.place.repository.*;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.place.service.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 수동 실행 전용: 실제 카카오 검색·재검색·도보를 MVC 응답까지 연결한다. DB는 대역이다. */
@Tag("external")
class PlaceWalkingLiveTest {
    @Test void liveKakaoThroughController() throws Exception {
        String key = System.getenv("KAKAO_API_KEY");
        assertNotNull(key, "KAKAO_API_KEY required");
        var local = new KakaoLocalClient(WebClient.builder(), "https://dapi.kakao.com", key);
        var walking = new KakaoWalkingClient(WebClient.builder(), "https://dapi.kakao.com", key);
        var centers = mock(StationSearchCenter.class);
        // 기존 강남역 검증 기준점. 외부 응답은 디스크에 저장하지 않는다.
        var lat = new BigDecimal("37.498095" );
        var lon = new BigDecimal("127.02761");
        when(centers.get("강남")).thenReturn(new StationSearchCenter.Coordinate(lat, lon));
        var candidates = local.searchCafesByDistance(new KakaoLocalClient.SearchCircle(lon.doubleValue(), lat.doubleValue(), 800), 1).documents();
        assertFalse(candidates.isEmpty(), "No live candidate");
        var selected = candidates.getLast();
        var identities = mock(RatingPlaceRepository.class);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var detail = new PlaceDetailService(identities, mock(CuratedPlaceRepository.class), mock(SubmissionPhotoStore.class),
                mock(PlaceRatingRepository.class), new ExternalPlaceResolver(new KakaoPlaceCollector(local), centers), manager);
        var service = new PlaceWalkingService(centers, detail, walking);
        var mvc = MockMvcBuilders.standaloneSetup(new PlaceWalkingController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        var response = mvc.perform(get("/api/places/walking-route").param("stationName", "강남").param("kakaoPlaceId", selected.id()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true)).andReturn().getResponse();
        var data = JsonMapper.builder().build().readTree(response.getContentAsString()).get("data");
        assertTrue(data.get("durationSeconds").asInt() > 0);
        assertTrue(data.get("distanceMeters").asInt() > 0);
        assertFalse(data.get("steps").isEmpty());
        assertTrue(data.get("placeId").isNull());
        verify(identities, never()).getOrCreate(anyString());
        System.out.printf("LIVE_WALK_OK seconds=%d meters=%d steps=%d%n", data.get("durationSeconds").asInt(),
                data.get("distanceMeters").asInt(), data.get("steps").size());
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_PARAMETER"));
    }
}
