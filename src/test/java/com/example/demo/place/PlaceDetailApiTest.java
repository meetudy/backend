package com.example.demo.place;

import com.example.demo.admin.config.AdminSecurityConfig;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.config.CorsConfig;
import com.example.demo.common.exception.*;
import com.example.demo.place.controller.PlaceDetailController;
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
@SpringJUnitConfig(PlaceDetailApiTest.Config.class)
@WebAppConfiguration
class PlaceDetailApiTest {
    @Configuration @EnableWebMvc
    @Import({AdminSecurityConfig.class, PlaceDetailController.class, PlaceDetailService.class, GlobalExceptionHandler.class})
    static class Config {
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
    private MockMvc mvc;

    @BeforeEach void setup() {
        reset(places, curated, photos, ratings, external, manager);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test void publicOwnDetailSerializesApprovedContentInOrder() throws Exception {
        var place = com.example.demo.place.entity.CuratedPlace.createReviewRequired("승인 이름", "주소",
                com.example.demo.place.entity.BasicSourceType.DIRECT, "검수", java.time.LocalDateTime.now());
        place.activate();
        place.applyApprovedDescription("승인 설명");
        when(places.findById(7L)).thenReturn(Optional.of(new RatingPlaceRepository.Target(7, "123", "ACTIVE")));
        when(curated.findByPlaceIdentityId(7L)).thenReturn(Optional.of(place));
        when(photos.publicIds(7L)).thenReturn(java.util.List.of(42L, 9L));
        when(ratings.summarize(7L)).thenReturn(new PlaceRatingRepository.Summary(new BigDecimal("4.3"), 3));
        mvc.perform(get("/api/places/detail").param("placeId", "7"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.name").value("승인 이름"))
                .andExpect(jsonPath("$.data.description").value("승인 설명"))
                .andExpect(jsonPath("$.data.photos[0].id").value(42))
                .andExpect(jsonPath("$.data.photos[0].url").value("/api/place-photos/42"))
                .andExpect(jsonPath("$.data.photos[1].id").value(9))
                .andExpect(jsonPath("$.data.facilities.powerLevel").value("UNKNOWN"))
                .andExpect(jsonPath("$.data.averageRating").value(4.3))
                .andExpect(jsonPath("$.data.ratingCount").value(3));
        verifyNoInteractions(external);
    }

    @Test void externalDetailPassesStationAndKeepsExplicitNullsWithoutCreatingIdentity() throws Exception {
        when(external.resolve("강남", "123")).thenReturn(new ExternalPlaceResolver.ResolvedPlace(
                "123", "외부 이름", "주소", new BigDecimal("37.5"), new BigDecimal("127"), "unused"));
        mvc.perform(get("/api/places/detail").param("kakaoPlaceId", "123").param("stationName", "강남"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.placeId").value(nullValue()))
                .andExpect(jsonPath("$.data.latitude").value(37.5))
                .andExpect(jsonPath("$.data.photos").isEmpty())
                .andExpect(jsonPath("$.data.averageRating").value(nullValue()))
                .andExpect(jsonPath("$.data.ratingCount").value(0));
        verify(external).resolve("강남", "123");
        verify(places, never()).getOrCreate(anyString());
    }

    @ParameterizedTest @ValueSource(strings = {"0", "-1", "1.5", "abc", "9223372036854775808"})
    void rejectsInvalidPlaceId(String id) throws Exception {
        mvc.perform(get("/api/places/detail").param("placeId", id))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_PARAMETER"));
        verifyNoInteractions(places, external);
    }

    @Test void requiresExactlyOneSelector() throws Exception {
        mvc.perform(get("/api/places/detail")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/detail").param("placeId", "7").param("kakaoPlaceId", "123"))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest @ValueSource(strings = {"HIDDEN", "REVIEW_REQUIRED"})
    void privatePlaceIs404(String visibility) throws Exception {
        when(places.findById(7L)).thenReturn(Optional.of(new RatingPlaceRepository.Target(7, "123", visibility)));
        mvc.perform(get("/api/places/detail").param("placeId", "7"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("PLACE_NOT_AVAILABLE"));
        verifyNoInteractions(external, photos, ratings);
    }

    @Test void missingPlaceIs404() throws Exception {
        mvc.perform(get("/api/places/detail").param("placeId", "7")).andExpect(status().isNotFound());
    }

    @Test void providerFailureIs502() throws Exception {
        when(external.resolve("강남", "123")).thenThrow(new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE));
        mvc.perform(get("/api/places/detail").param("kakaoPlaceId", "123").param("stationName", "강남"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.error.code").value("PLACE_PROVIDER_UNAVAILABLE"));
    }

    @Test void onlyGetIsPublicAndFrontendPreflightWorks() throws Exception {
        mvc.perform(post("/api/places/detail")).andExpect(status().isForbidden());
        mvc.perform(options("/api/places/detail").header("Origin", "https://frontend.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "https://frontend.example"));
    }
}
