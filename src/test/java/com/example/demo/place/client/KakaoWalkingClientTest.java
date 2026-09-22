package com.example.demo.place.client;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** 통신 대역과 실제 JSON 디코더로 요청 좌표·최단 옵션 및 실패 시 시간 비생성을 검증한다. */
class KakaoWalkingClientTest {
    private static final String BODY = """
            {"status":"OK","route":{"properties":{"totalDistance":307,"totalTime":294,"landingUrl":"ignored"},
            "legs":[{"properties":{"time":294},"steps":[{"properties":{"distance":307,"time":294,
            "guidance":"2번 출구 방향","x":127,"y":37},"path":{"points":[[127,37],[127.001,37.001]]}}]}]}}
            """;

    private KakaoWalkingClient client(String body, HttpStatus status, AtomicInteger calls) {
        return new KakaoWalkingClient(WebClient.builder().exchangeFunction(request -> {
            calls.incrementAndGet();
            assertEquals("/v2/routing/walk", request.url().getPath());
            assertEquals("KakaoAK test-only", request.headers().getFirst("Authorization"));
            var query = request.url().getQuery();
            assertTrue(query.contains("start_x=127&start_y=37&end_x=127.001&end_y=37.001"));
            assertTrue(query.contains("route_mode=SHORTEST"));
            assertTrue(query.contains("output_coord=WGS84"));
            return Mono.just(ClientResponse.create(status).header("Content-Type", "application/json").body(body).build());
        }), "https://example.test", "test-only");
    }

    private KakaoWalkingClient.Route find(KakaoWalkingClient client) {
        return client.find(new BigDecimal("127"), new BigDecimal("37"),
                new BigDecimal("127.001"), new BigDecimal("37.001"));
    }

    @Test void preservesSecondsMetersGuidanceAndLongitudeFirstCoordinates() {
        var calls = new AtomicInteger();
        var route = find(client(BODY, HttpStatus.OK, calls));
        assertEquals(294, route.properties().totalTime());
        assertEquals(307, route.properties().totalDistance());
        assertEquals("2번 출구 방향", route.legs().getFirst().steps().getFirst().properties().guidance());
        assertEquals(new BigDecimal("127"), route.legs().getFirst().steps().getFirst().path().points().getFirst().getFirst());
        assertEquals(1, calls.get());
    }

    @ParameterizedTest @ValueSource(strings = {"", "{}", "null", "not-json",
            "{\"status\":\"OK\"}", "{\"status\":\"SAME_POINT\"}", "{\"status\":\"ROUTE_RESULT_NOT_FOUND\"}"})
    void invalidOrUnsuccessfulResponseNeverInventsTime(String body) {
        var calls = new AtomicInteger();
        assertEquals(ErrorCode.WALKING_ROUTE_UNAVAILABLE,
                assertThrows(BusinessException.class, () -> find(client(body, HttpStatus.OK, calls))).getErrorCode());
        assertEquals(1, calls.get());
    }

    @ParameterizedTest @ValueSource(strings = {"null", "-1"})
    void invalidTimeIsNotConvertedToZero(String value) {
        assertThrows(BusinessException.class, () -> find(client(BODY.replace("\"totalTime\":294", "\"totalTime\":" + value),
                HttpStatus.OK, new AtomicInteger())));
    }

    @Test void outOfRangeProviderCoordinatesFail() {
        assertThrows(BusinessException.class, () -> find(client(BODY.replace("[127,37]", "[127,137]"),
                HttpStatus.OK, new AtomicInteger())));
    }

    @Test void httpFailureDoesNotRetryOrExposeProviderBody() {
        var calls = new AtomicInteger();
        var error = assertThrows(BusinessException.class, () -> find(client("private-provider-body", HttpStatus.TOO_MANY_REQUESTS, calls)));
        assertEquals(ErrorCode.WALKING_ROUTE_UNAVAILABLE, error.getErrorCode());
        assertFalse(error.getMessage().contains("private-provider-body"));
        assertEquals(1, calls.get());
    }

    @Test void missingCoordinatesFailBeforeNetwork() {
        var calls = new AtomicInteger();
        var client = client(BODY, HttpStatus.OK, calls);
        assertEquals(ErrorCode.INVALID_PARAMETER, assertThrows(BusinessException.class,
                () -> client.find(null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)).getErrorCode());
        assertEquals(0, calls.get());
    }
}
