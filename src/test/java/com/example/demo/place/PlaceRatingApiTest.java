package com.example.demo.place;

import com.example.demo.admin.config.AdminSecurityConfig;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.config.CorsConfig;
import com.example.demo.common.exception.*;
import com.example.demo.place.controller.PlaceRatingController;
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

/** 실제 MVC·보안·CORS·서비스를 연결해 HTTP 타입 검증과 익명 호출 계약을 검증한다. DB/카카오는 대역이다. */
@SpringJUnitConfig(PlaceRatingApiTest.Config.class)
@WebAppConfiguration
class PlaceRatingApiTest {
    @Configuration @EnableWebMvc
    @Import({AdminSecurityConfig.class, PlaceRatingController.class, PlaceRatingService.class, GlobalExceptionHandler.class})
    static class Config {
        @Bean AdminRepository admins() { return mock(AdminRepository.class); }
        @Bean ObjectMapper mapper() { return JsonMapper.builder().build(); }
        @Bean RatingPlaceRepository places() { return mock(RatingPlaceRepository.class); }
        @Bean PlaceRatingRepository ratings() { return mock(PlaceRatingRepository.class); }
        @Bean ExternalPlaceResolver external() { return mock(ExternalPlaceResolver.class); }
        @Bean PlatformTransactionManager manager() { return mock(PlatformTransactionManager.class); }
        @Bean CorsConfig cors() { return new CorsConfig(new String[]{"https://frontend.example"}, new String[0]); }
    }

    @Autowired WebApplicationContext context;
    @Autowired RatingPlaceRepository places;
    @Autowired PlaceRatingRepository ratings;
    @Autowired ExternalPlaceResolver external;
    @Autowired PlatformTransactionManager manager;
    private MockMvc mvc;
    private final String user = "550e8400-e29b-41d4-a716-446655440000";

    @BeforeEach void setup() {
        reset(places, ratings, external, manager);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var own = new RatingPlaceRepository.Target(1L, null, "ACTIVE");
        when(places.findById(1L)).thenReturn(Optional.of(own));
        when(places.lockById(1L)).thenReturn(Optional.of(own));
        when(ratings.summarize(1L)).thenReturn(new PlaceRatingRepository.Summary(new BigDecimal("4.0"), 1));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test void anonymousPutReturnsEnvelopeAndNoIdentityLeak() throws Exception {
        mvc.perform(put("/api/places/rating").header("X-Anonymous-Id", user.toUpperCase(java.util.Locale.ROOT))
                        .contentType("application/json").content("{\"placeId\":1,\"score\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.placeId").value(1)).andExpect(jsonPath("$.data.myRating").value(4))
                .andExpect(jsonPath("$.data.averageRating").value(4.0)).andExpect(jsonPath("$.data.ratingCount").value(1))
                .andExpect(content().string(not(containsString(user))));
        verify(ratings).upsert(new PlaceRatingId(1L, user), 4);
    }

    @Test void externalPutPassesStationAndReturnsIssuedIdentity() throws Exception {
        when(places.getOrCreate("123")).thenReturn(1L);
        when(places.lockById(1L)).thenReturn(Optional.of(new RatingPlaceRepository.Target(1L, "123", null)));
        mvc.perform(put("/api/places/rating").header("X-Anonymous-Id", user).contentType("application/json")
                        .content("{\"kakaoPlaceId\":\"123\",\"stationName\":\"강남\",\"score\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.placeId").value(1));
        verify(external).resolve("강남", "123");
    }

    @ParameterizedTest
    @ValueSource(strings = {"4.5", "4.0", "4e0", "\"4\"", "true", "[]", "{}", "null", "0", "6", "2147483648"})
    void rejectsNonIntegerOrInvalidScoreBeforeServiceWrite(String score) throws Exception {
        mvc.perform(put("/api/places/rating").header("X-Anonymous-Id", user).contentType("application/json")
                        .content("{\"placeId\":1,\"score\":" + score + "}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_PARAMETER"));
        verifyNoInteractions(places, ratings, external);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "\"1\"", "true", "0", "-1", "9223372036854775808"})
    void rejectsInvalidPlaceNumberWithoutTruncating(String id) throws Exception {
        mvc.perform(put("/api/places/rating").header("X-Anonymous-Id", user).contentType("application/json")
                        .content("{\"placeId\":" + id + ",\"score\":4}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(places, ratings, external);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"placeId\":1}", "{\"score\":4}",
            "{\"placeId\":1,\"kakaoPlaceId\":\"123\",\"score\":4}", "{broken", "null", "[]"})
    void rejectsMissingOrMalformedBody(String body) throws Exception {
        mvc.perform(put("/api/places/rating").header("X-Anonymous-Id", user).contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_PARAMETER"));
        verifyNoInteractions(ratings, external);
    }

    @Test void missingAndMalformedHeaderAre400() throws Exception {
        mvc.perform(put("/api/places/rating").contentType("application/json").content("{\"placeId\":1,\"score\":4}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/rating/me").param("placeId", "1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/rating/me").header("X-Anonymous-Id", "1-1-1-1-1").param("placeId", "1"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ratings, external);
    }

    @Test void getReturnsMyScoreAndExplicitNullWithoutExternalLookup() throws Exception {
        when(ratings.findMyScore(new PlaceRatingId(1L, user))).thenReturn(Optional.of(4));
        mvc.perform(get("/api/places/rating/me").header("X-Anonymous-Id", user).param("placeId", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.myRating").value(4));
        mvc.perform(get("/api/places/rating/me").header("X-Anonymous-Id", user).param("kakaoPlaceId", "123"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("\"myRating\":null")));
        verifyNoInteractions(external);
        verify(places, never()).getOrCreate(any());
    }

    @Test void getRejectsAmbiguousAndMalformedSelectors() throws Exception {
        mvc.perform(get("/api/places/rating/me").header("X-Anonymous-Id", user))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/rating/me").header("X-Anonymous-Id", user).param("placeId", "1").param("kakaoPlaceId", "123"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/places/rating/me").header("X-Anonymous-Id", user).param("placeId", "1.5"))
                .andExpect(status().isBadRequest());
    }

    @Test void providerFailureAndUnsearchableTargetKeepDifferentErrors() throws Exception {
        for (var code : new ErrorCode[]{ErrorCode.PLACE_PROVIDER_UNAVAILABLE, ErrorCode.PLACE_NOT_IN_SEARCH_RESULTS}) {
            doThrow(new BusinessException(code)).when(external).resolve("강남", "123");
            mvc.perform(put("/api/places/rating").header("X-Anonymous-Id", user).contentType("application/json")
                            .content("{\"kakaoPlaceId\":\"123\",\"stationName\":\"강남\",\"score\":4}"))
                    .andExpect(status().is(code.getStatus().value())).andExpect(jsonPath("$.error.code").value(code.name()));
        }
        verifyNoInteractions(ratings);
    }

    @Test void unavailablePlaceReturns404() throws Exception {
        mvc.perform(get("/api/places/rating/me").header("X-Anonymous-Id", user).param("placeId", "999"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("PLACE_NOT_AVAILABLE"));
    }

    @Test void corsAllowsConfiguredOriginAndAnonymousHeaderOnly() throws Exception {
        mvc.perform(options("/api/places/rating").header("Origin", "https://frontend.example")
                        .header("Access-Control-Request-Method", "PUT")
                        .header("Access-Control-Request-Headers", "content-type,x-anonymous-id"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "https://frontend.example"))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("x-anonymous-id")))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        mvc.perform(options("/api/places/rating").header("Origin", "https://unlisted.example")
                        .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isForbidden());
    }

    @Test void unrelatedRatingMethodsRemainBlocked() throws Exception {
        mvc.perform(delete("/api/places/rating")).andExpect(status().isForbidden());
        mvc.perform(post("/api/places/rating")).andExpect(status().isForbidden());
    }
}
