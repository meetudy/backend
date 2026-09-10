package com.example.demo.place.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;
import java.util.Locale;

/**
 * Kakao Local API 의 카테고리 장소 검색을 감싼 클라이언트.
 *
 * <p>이 클래스는 "카카오 요청/응답 형식"까지만 안다. 5×5 격자 생성, Kakao ID 중복 제거,
 * 자체 장소와의 메모리 병합은 상위 서비스의 책임이다. Kakao 검색 응답은 DB에 저장하지 않는다.
 * 외부 API 통신과 수집 정책을 분리해야 격자 크기를 바꿔도 HTTP 코드를 다시 고치지 않는다.</p>
 *
 * <p>서버는 Spring MVC 지만 외부 호출에는 {@link WebClient}를 쓴다. 여기서는 동기 서비스 흐름에
 * 맞춰 마지막에 block 하며, MVC 요청 스레드 하나가 Kakao 응답을 기다리는 구조다. 추후 여러 칸을
 * 병렬 호출할 필요가 생기면 반환 타입을 reactive 체인으로 올리는 선택을 다시 검토한다.</p>
 */
@Component
public class KakaoLocalClient {

    private static final String CATEGORY_SEARCH_PATH = "/v2/local/search/category.json";
    private static final String KEYWORD_SEARCH_PATH = "/v2/local/search/keyword.json";
    private static final String CAFE_CATEGORY_CODE = "CE7";
    private static final int PAGE_SIZE = 15;
    private static final int LAST_PAGE = 3;

    private final WebClient webClient;

    /**
     * {@code WebClient.Builder}는 Boot 가 연결·JSON 설정을 적용해 만들어 둔 빈이다.
     * FastAPI 에서 설정으로 만든 공용 httpx Client 를 의존성으로 받는 것과 비슷하다.
     */
    public KakaoLocalClient(
            WebClient.Builder builder,
            @Value("${kakao.local.base-url:https://dapi.kakao.com}") String baseUrl,
            @Value("${kakao.local.api-key}") String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("KAKAO_API_KEY must not be blank");
        }
        this.webClient = builder
                .baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "KakaoAK " + apiKey)
                .build();
    }

    /** 한 사각형 안의 카페 한 페이지를 조회한다. 페이지당 15개, 최대 3페이지가 Kakao 제한이다. */
    public CategorySearchResponse searchCafes(SearchRectangle rectangle, int page) {
        validatePage(page);

        CategorySearchResponse response = webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path(CATEGORY_SEARCH_PATH)
                        .queryParam("category_group_code", CAFE_CATEGORY_CODE)
                        .queryParam("rect", rectangle.asQueryValue())
                        .queryParam("page", page)
                        .queryParam("size", PAGE_SIZE)
                        .build())
                .retrieve()
                .bodyToMono(CategorySearchResponse.class)
                .timeout(java.time.Duration.ofSeconds(10))
                .block();

        if (response == null) {
            throw new IllegalStateException("Kakao Local API returned an empty body");
        }
        return response;
    }

    /** 역 중심 반경 안의 카페를 가까운 순서로 한 페이지 조회한다. */
    public CategorySearchResponse searchCafesByDistance(SearchCircle circle, int page) {
        validatePage(page);

        CategorySearchResponse response = webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path(CATEGORY_SEARCH_PATH)
                        .queryParam("category_group_code", CAFE_CATEGORY_CODE)
                        .queryParam("x", formatCoordinate(circle.centerLongitude()))
                        .queryParam("y", formatCoordinate(circle.centerLatitude()))
                        .queryParam("radius", circle.radiusMeters())
                        .queryParam("sort", "distance")
                        .queryParam("page", page)
                        .queryParam("size", PAGE_SIZE)
                        .build())
                .retrieve()
                .bodyToMono(CategorySearchResponse.class)
                .timeout(java.time.Duration.ofSeconds(10))
                .block();

        if (response == null) {
            throw new IllegalStateException("Kakao Local API returned an empty body");
        }
        return response;
    }

    /**
     * 상호와 주소로 현재 Kakao 장소를 한 페이지 조회한다.
     *
     * <p>카테고리 검색은 주변 후보를 넓게 찾을 때 쓰고, 키워드 검색은 오래된 외부 시드가 지금도
     * 같은 장소로 등록되어 있는지 대조할 때 쓴다. 검색 결과가 없다는 사실만으로 폐업을 단정하지는
     * 않으며, 상위 서비스가 이름·주소 일치 여부를 별도로 판정해야 한다.</p>
     */
    public CategorySearchResponse searchKeyword(String query, int page) {
        return searchKeyword(query, page, false);
    }

    /** 사용자 제안용 카페 검색. 기존 시드 검수 검색은 업종 제한 없이 유지한다. */
    public CategorySearchResponse searchCafeKeyword(String query, int page) {
        return searchKeyword(query, page, true);
    }

    private CategorySearchResponse searchKeyword(String query, int page, boolean cafesOnly) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        validatePage(page);

        CategorySearchResponse response = webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path(KEYWORD_SEARCH_PATH)
                        .queryParam("query", query)
                        .queryParamIfPresent("category_group_code", cafesOnly ? java.util.Optional.of(CAFE_CATEGORY_CODE) : java.util.Optional.empty())
                        .queryParam("page", page)
                        .queryParam("size", PAGE_SIZE)
                        .build())
                .retrieve()
                .bodyToMono(CategorySearchResponse.class)
                .timeout(java.time.Duration.ofSeconds(10))
                .block();

        if (response == null) {
            throw new IllegalStateException("Kakao Local API returned an empty body");
        }
        return response;
    }

    private void validatePage(int page) {
        if (page < 1 || page > LAST_PAGE) {
            throw new IllegalArgumentException("page must be between 1 and 3");
        }
    }

    private String formatCoordinate(double value) {
        return String.format(Locale.ROOT, "%.7f", value);
    }

    /** Kakao 의 rect 순서인 좌·하·우·상 경계를 표현한다. */
    public record SearchRectangle(
            double leftLongitude,
            double bottomLatitude,
            double rightLongitude,
            double topLatitude) {

        public SearchRectangle {
            if (leftLongitude >= rightLongitude || bottomLatitude >= topLatitude) {
                throw new IllegalArgumentException("rectangle boundaries are reversed");
            }
        }

        private String asQueryValue() {
            return String.format(Locale.ROOT, "%.7f,%.7f,%.7f,%.7f",
                    leftLongitude, bottomLatitude, rightLongitude, topLatitude);
        }
    }

    /** 중심 좌표와 반경으로 거리순 검색할 영역을 표현한다. */
    public record SearchCircle(
            double centerLongitude,
            double centerLatitude,
            int radiusMeters) {

        public SearchCircle {
            if (centerLongitude < -180 || centerLongitude > 180
                    || centerLatitude < -90 || centerLatitude > 90) {
                throw new IllegalArgumentException("center coordinates are out of range");
            }
            if (radiusMeters < 1 || radiusMeters > 20_000) {
                throw new IllegalArgumentException("radius must be between 1 and 20000 meters");
            }
        }
    }

    /* JSON 필드명과 record component 이름을 그대로 맞춰 별도 매핑 어노테이션을 없앴다. */
    public record CategorySearchResponse(Meta meta, List<KakaoPlace> documents) {
    }

    public record Meta(int total_count, int pageable_count, boolean is_end) {
        public boolean isSaturated() {
            return total_count > pageable_count;
        }
    }

    public record KakaoPlace(
            String id,
            String place_name,
            String category_name,
            String category_group_code,
            String category_group_name,
            String phone,
            String address_name,
            String road_address_name,
            String x,
            String y,
            String place_url,
            String distance) {
    }
}
