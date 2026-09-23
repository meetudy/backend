package com.example.demo.place.collector;

import com.example.demo.place.client.KakaoLocalClient;
import com.example.demo.place.client.KakaoLocalClient.CategorySearchResponse;
import com.example.demo.place.client.KakaoLocalClient.KakaoPlace;
import com.example.demo.place.client.KakaoLocalClient.SearchCircle;
import com.example.demo.place.client.KakaoLocalClient.SearchRectangle;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * 한 검색 영역의 Kakao 카페를 최대 3페이지까지 모은다.
 *
 * <p>페이지 호출 중 하나라도 실패하면 예외를 잡지 않고 호출자에게 그대로 전달한다.
 * 부분 결과를 반환하면 사용자는 그것이 전체 후보라고 오해할 수 있으므로, 세 페이지를 하나의
 * 수집 작업으로 취급한다.</p>
 *
 * <p>같은 장소가 페이지 경계에서 중복될 가능성에 대비해 Kakao 장소 ID로 중복 제거한다.
 * {@link LinkedHashMap}을 사용하므로 Kakao가 준 첫 노출 순서는 유지된다.</p>
 */
@Component
public class KakaoPlaceCollector {

    private static final int LAST_PAGE = 3;

    private final KakaoLocalClient client;
    private final Cache<SearchCircle, List<KakaoPlace>> nearby;

    @Autowired
    public KakaoPlaceCollector(KakaoLocalClient client) {
        this(client, Ticker.systemTicker());
    }

    // 테스트에서는 시간을 직접 진행시켜 실제 1분 대기 없이 만료 경계를 확인한다.
    KakaoPlaceCollector(KakaoLocalClient client, Ticker ticker) {
        this.client = client;
        this.nearby = Caffeine.newBuilder()
                .maximumSize(256)
                .expireAfterWrite(Duration.ofMinutes(1))
                .ticker(ticker)
                .build();
    }

    /**
     * {@code is_end=true}이면 남은 페이지를 호출하지 않고, 아니면 3페이지까지 조회한다.
     */
    public List<KakaoPlace> collect(SearchRectangle rectangle) {
        return collectPages(page -> client.searchCafes(rectangle, page));
    }

    /**
     * 좌표·반경이 같은 검색은 완료 후 1분간 공유한다. 조회만으로 만료 시각을 연장하지 않는다.
     * get의 원자적 로딩으로 동시 미스도 한 번의 수집을 공유한다. 예외·부분 결과는 캐시하지 않는다.
     * 자체 승인 상태·시설·별점은 여기 넣지 않아 각 서비스의 최신 DB 검사를 유지한다.
     */
    public List<KakaoPlace> collectByDistance(SearchCircle circle) {
        return nearby.get(circle,
                key -> collectPages(page -> client.searchCafesByDistance(key, page)));
    }

    private List<KakaoPlace> collectPages(IntFunction<CategorySearchResponse> fetchPage) {
        Map<String, KakaoPlace> uniquePlaces = new LinkedHashMap<>();

        for (int page = 1; page <= LAST_PAGE; page++) {
            // 예외를 잡지 않는다. 어느 페이지든 실패하면 부분 목록 대신 전체 수집이 실패한다.
            CategorySearchResponse response = fetchPage.apply(page);

            for (KakaoPlace place : response.documents()) {
                uniquePlaces.putIfAbsent(place.id(), place);
            }

            if (response.meta().is_end()) {
                break;
            }
        }

        return List.copyOf(uniquePlaces.values());
    }
}
