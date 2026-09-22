package com.example.demo.place;

import com.example.demo.admin.config.AdminSecurityConfig;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.config.CorsConfig;
import com.example.demo.common.exception.*;
import com.example.demo.place.controller.PlaceWalkingController;
import com.example.demo.place.client.KakaoWalkingClient;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.place.entity.PlaceRatingId;
import com.example.demo.place.repository.*;
import com.example.demo.place.service.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.Optional;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 실제 MVC·보안·CORS·서비스를 연결해 상세 응답과 공개 조회 계약을 검증한다. DB/카카오는 대역이다. */
@SpringJUnitConfig(PlaceWalkingApiTest.Config.class)
@WebAppConfiguration
class PlaceWalkingApiTest {
    @Configuration @EnableWebMvc
    @Import({AdminSecurityConfig.class, PlaceWalkingController.class, PlaceWalkingService.class, PlaceDetailService.class, GlobalExceptionHandler.class})
    static class Config {
        @Bean StationSearchCenter centers() { return mock(StationSearchCenter.class); }
        @Bean KakaoWalkingClient walking() { return mock(KakaoWalkingClient.class); }
        @Bean AdminRepository admins() { return mock(AdminRepository.class); }
        @Bean ObjectMapper mapper() { return JsonMapper.builder().build(); }
        @Bean RatingPlaceRepository places() { return mock(RatingPlaceRepository.class); }
        @Bean CuratedPlaceRepository curated() { return mock(CuratedPlaceRepository.class); }
        @Bean SubmissionPhotoStore photos() { return mock(SubmissionPhotoStore.class); }
        @Bean PlaceRatingRepository ratings() { return mock(PlaceRatingRepository.class); }
        @Bean ExternalPlaceResolver external() { return mock(ExternalPlaceResolver.class); }
        @Bean PlatformTransactionManager manager() { return mock(PlatformTransactionManager.class); }
        @Bean CorsConfig cors() { return new CorsConfig(new String[]{"https://frontend.example"}, new String[0]); }
    }

    @Autowired WebApplicationContext context;
    @Autowired RatingPlaceRepository places;
    @Autowired CuratedPlaceRepository curated;
    @Autowired SubmissionPhotoStore photos;
    @Autowired PlaceRatingRepository ratings;
    @Autowired ExternalPlaceResolver external;
    @Autowired PlatformTransactionManager manager;
    @Autowired StationSearchCenter centers;
    @Autowired KakaoWalkingClient walking;
    private MockMvc mvc;

    @BeforeEach void setup() {
        reset(places, curated, photos, ratings, external, manager, centers, walking);
        when(centers.get("강남")).thenReturn(new StationSearchCenter.Coordinate(new BigDecimal("37"), new BigDecimal("127")));
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test void anonymousExternalRequestReturnsUnitsCoordinatesAndExplicitNullId() throws Exception {
        when(external.resolve("강남", "123")).thenReturn(new ExternalPlaceResolver.ResolvedPlace(
                "123", "카페", "주소", new BigDecimal("37.1"), new BigDecimal("127.1"), "unused"));
        var step = new KakaoWalkingClient.Step(new KakaoWalkingClient.StepProperties(307, 294, "2번 출구 방향"),
                new KakaoWalkingClient.Path(java.util.List.of(java.util.List.of(new BigDecimal("127.1"), new BigDecimal("37.1")))));
        when(walking.find(new BigDecimal("127"), new BigDecimal("37"), new BigDecimal("127.1"), new BigDecimal("37.1")))
                .thenReturn(new KakaoWalkingClient.Route(new KakaoWalkingClient.Properties(307, 294),
                        java.util.List.of(new KakaoWalkingClient.Leg(java.util.List.of(step)))));
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남").param("kakaoPlaceId", "123"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.placeId").value(nullValue()))
                .andExpect(jsonPath("$.data.kakaoPlaceId").value("123"))
                .andExpect(jsonPath("$.data.durationSeconds").value(294))
                .andExpect(jsonPath("$.data.distanceMeters").value(307))
                .andExpect(jsonPath("$.data.steps[0].guidance").value("2번 출구 방향"))
                .andExpect(jsonPath("$.data.steps[0].points[0][0]").value(127.1))
                .andExpect(jsonPath("$.data.steps[0].points[0][1]").value(37.1));
        verify(places, never()).getOrCreate(anyString());
    }

    @ParameterizedTest @ValueSource(strings = {"0", "-1", "1.5", "abc", "9223372036854775808"})
    void invalidIdIs400(String id) throws Exception {
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남").param("placeId", id))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_PARAMETER"));
        verifyNoInteractions(walking);
    }

    @Test void missingStationAndAmbiguousSelectorAre400() throws Exception {
        mvc.perform(get("/api/places/walking-route").param("placeId", "7")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/walking-route").param("stationName", " ").param("placeId", "7"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남").param("placeId", "7").param("kakaoPlaceId", "123"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(walking);
    }

    @ParameterizedTest @ValueSource(strings = {"HIDDEN", "REVIEW_REQUIRED"})
    void privatePlaceIs404(String visibility) throws Exception {
        when(places.findById(7L)).thenReturn(Optional.of(new RatingPlaceRepository.Target(7, "123", visibility)));
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남").param("placeId", "7"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("PLACE_NOT_AVAILABLE"));
        verifyNoInteractions(walking);
    }

    @Test void ownPlaceWithoutCoordinatesIs502WithoutProviderCall() throws Exception {
        var place = com.example.demo.place.entity.CuratedPlace.createReviewRequired("이름", "주소",
                com.example.demo.place.entity.BasicSourceType.DIRECT, "검수", java.time.LocalDateTime.now());
        place.activate();
        when(places.findById(7L)).thenReturn(Optional.of(new RatingPlaceRepository.Target(7, null, "ACTIVE")));
        when(curated.findByPlaceIdentityId(7L)).thenReturn(Optional.of(place));
        when(ratings.summarize(7L)).thenReturn(new PlaceRatingRepository.Summary(null, 0));
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남").param("placeId", "7"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.error.code").value("WALKING_ROUTE_UNAVAILABLE"))
                .andExpect(jsonPath("$.data").doesNotExist());
        verifyNoInteractions(walking, external);
    }

    @Test void providerFailureHasNoEstimatedDuration() throws Exception {
        when(external.resolve("강남", "123")).thenReturn(new ExternalPlaceResolver.ResolvedPlace(
                "123", "카페", "주소", new BigDecimal("37.1"), new BigDecimal("127.1"), "unused"));
        when(walking.find(any(), any(), any(), any())).thenThrow(new BusinessException(ErrorCode.WALKING_ROUTE_UNAVAILABLE));
        mvc.perform(get("/api/places/walking-route").param("stationName", "강남").param("kakaoPlaceId", "123"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.error.code").value("WALKING_ROUTE_UNAVAILABLE"))
                .andExpect(jsonPath("$.data").doesNotExist());
        verify(walking, times(1)).find(any(), any(), any(), any());
    }

    @Test void getCorsIsAllowedButWritesAndUnapprovedOriginAreDenied() throws Exception {
        mvc.perform(options("/api/places/walking-route").header("Origin", "https://frontend.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "https://frontend.example"));
        mvc.perform(get("/api/places/walking-route").header("Origin", "https://unapproved.example"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/places/walking-route")).andExpect(status().isForbidden());
        mvc.perform(put("/api/places/walking-route")).andExpect(status().isForbidden());
    }
}
