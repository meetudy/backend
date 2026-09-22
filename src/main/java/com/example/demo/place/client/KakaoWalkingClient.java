package com.example.demo.place.client;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

/** 카카오 최단 도보 경로를 요청한다. 응답을 저장하거나 실패 시간을 추정하지 않는다. */
@Component
public class KakaoWalkingClient {
    private final WebClient client;

    public KakaoWalkingClient(WebClient.Builder builder,
                              @Value("${kakao.local.base-url:https://dapi.kakao.com}") String baseUrl,
                              @Value("${kakao.local.api-key}") String apiKey) {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalStateException("KAKAO_API_KEY must not be blank");
        client = builder.clone().baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "KakaoAK " + apiKey).build();
    }

    public Route find(BigDecimal startLongitude, BigDecimal startLatitude,
                      BigDecimal endLongitude, BigDecimal endLatitude) {
        if (!coordinate(startLongitude, 180) || !coordinate(endLongitude, 180)
                || !coordinate(startLatitude, 90) || !coordinate(endLatitude, 90)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        try {
            var response = client.get().uri(uri -> uri.path("/v2/routing/walk")
                            .queryParam("start_x", startLongitude.toPlainString())
                            .queryParam("start_y", startLatitude.toPlainString())
                            .queryParam("end_x", endLongitude.toPlainString())
                            .queryParam("end_y", endLatitude.toPlainString())
                            .queryParam("input_coord", "WGS84").queryParam("output_coord", "WGS84")
                            .queryParam("route_mode", "SHORTEST").build())
                    .retrieve().bodyToMono(Response.class).timeout(Duration.ofSeconds(10)).block();
            if (response == null || !"OK".equals(response.status()) || !valid(response.route())) throw unavailable();
            return response.route();
        } catch (RuntimeException error) {
            // URL·키·제공처 응답 원문을 사용자 오류나 로그에 복사하지 않는다.
            throw unavailable();
        }
    }

    private static boolean valid(Route route) {
        if (route == null || route.properties() == null || !nonnegative(route.properties().totalTime())
                || !nonnegative(route.properties().totalDistance()) || route.legs() == null || route.legs().isEmpty()) return false;
        for (var leg : route.legs()) {
            if (leg == null || leg.steps() == null || leg.steps().isEmpty()) return false;
            for (var step : leg.steps()) {
                if (step == null || step.properties() == null || !nonnegative(step.properties().time())
                        || !nonnegative(step.properties().distance()) || step.path() == null
                        || step.path().points() == null || step.path().points().isEmpty()) return false;
                for (var point : step.path().points()) {
                    if (point == null || point.size() != 2 || !coordinate(point.get(0), 180)
                            || !coordinate(point.get(1), 90)) return false;
                }
            }
        }
        return true;
    }

    private static boolean coordinate(BigDecimal value, int limit) {
        return value != null && value.abs().compareTo(BigDecimal.valueOf(limit)) <= 0;
    }
    private static boolean nonnegative(Integer value) { return value != null && value >= 0; }
    private static BusinessException unavailable() { return new BusinessException(ErrorCode.WALKING_ROUTE_UNAVAILABLE); }

    // 래퍼 타입을 사용해 누락된 시간이 0초로 둔갑하지 않도록 한다. 좌표 순서는 [경도, 위도]다.
    public record Response(String status, Route route) {}
    public record Route(Properties properties, List<Leg> legs) {}
    public record Properties(Integer totalDistance, Integer totalTime) {}
    public record Leg(List<Step> steps) {}
    public record Step(StepProperties properties, Path path) {}
    public record StepProperties(Integer distance, Integer time, String guidance) {}
    public record Path(List<List<BigDecimal>> points) {}
}
