package com.example.demo.place.collector;

import com.example.demo.place.client.KakaoLocalClient;
import com.example.demo.place.client.KakaoLocalClient.CategorySearchResponse;
import com.example.demo.place.client.KakaoLocalClient.KakaoPlace;
import com.example.demo.place.client.KakaoLocalClient.Meta;
import com.example.demo.place.client.KakaoLocalClient.SearchCircle;
import com.example.demo.place.client.KakaoLocalClient.SearchRectangle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 외부 HTTP 호출 없이 Kakao 페이지 수집 정책만 검증한다. */
class KakaoPlaceCollectorTest {

    private FakeKakaoLocalClient client;
    private KakaoPlaceCollector collector;
    private SearchRectangle rectangle;

    @BeforeEach
    void setUp() {
        client = new FakeKakaoLocalClient();
        collector = new KakaoPlaceCollector(client);
        rectangle = new SearchRectangle(126.9, 37.4, 127.0, 37.5);
    }

    @Test
    @DisplayName("is_end가 나오면 중단하고 Kakao ID 중복을 첫 노출 순서대로 제거한다")
    void stopsAtLastPageAndDeduplicatesByKakaoId() {
        client.responds(1, response(false, place("A"), place("B")));
        client.responds(2, response(true, place("B"), place("C")));

        List<KakaoPlace> result = collector.collect(rectangle);

        assertEquals(List.of("A", "B", "C"), result.stream().map(KakaoPlace::id).toList());
        assertEquals(List.of(1, 2), client.calledPages());
    }

    @Test
    @DisplayName("is_end가 아니어도 Kakao 제한인 3페이지만 호출한다")
    void stopsAfterThreePages() {
        client.responds(1, response(false, place("A")));
        client.responds(2, response(false, place("B")));
        client.responds(3, response(false, place("C")));

        List<KakaoPlace> result = collector.collect(rectangle);

        assertEquals(3, result.size());
        assertEquals(List.of(1, 2, 3), client.calledPages());
    }

    @Test
    @DisplayName("중간 페이지 호출이 실패하면 앞 페이지의 부분 결과를 반환하지 않는다")
    void failsWholeCollectionWhenAnyPageFails() {
        RuntimeException upstreamFailure = new RuntimeException("Kakao timeout");
        client.responds(1, response(false, place("A")));
        client.fails(2, upstreamFailure);

        RuntimeException thrown = assertThrows(
                RuntimeException.class,
                () -> collector.collect(rectangle));

        assertSame(upstreamFailure, thrown);
        assertEquals(List.of(1, 2), client.calledPages());
    }

    @Test
    @DisplayName("거리순 수집도 같은 3페이지·전체 실패 정책을 사용한다")
    void collectsDistanceSortedPagesWithSamePolicy() {
        SearchCircle circle = new SearchCircle(127.0, 37.5, 1_000);
        client.responds(1, response(false, place("A")));
        client.responds(2, response(true, place("B")));

        List<KakaoPlace> result = collector.collectByDistance(circle);

        assertEquals(List.of("A", "B"), result.stream().map(KakaoPlace::id).toList());
        assertEquals(List.of(1, 2), client.calledPages());
        assertEquals(List.of(circle, circle), client.calledCircles());
    }

    private CategorySearchResponse response(boolean isEnd, KakaoPlace... places) {
        return new CategorySearchResponse(
                new Meta(places.length, places.length, isEnd),
                List.of(places));
    }

    private KakaoPlace place(String id) {
        return new KakaoPlace(
                id,
                "카페 " + id,
                "음식점 > 카페",
                "CE7",
                "카페",
                "",
                "서울",
                "서울",
                "127.0",
                "37.5",
                "https://place.map.kakao.com/" + id,
                "");
    }

    /** HTTP 대신 페이지별 응답과 호출 순서만 기록하는 테스트 대역이다. */
    private static final class FakeKakaoLocalClient extends KakaoLocalClient {

        private final Map<Integer, Object> outcomes = new HashMap<>();
        private final List<Integer> calledPages = new ArrayList<>();
        private final List<SearchCircle> calledCircles = new ArrayList<>();

        private FakeKakaoLocalClient() {
            super(WebClient.builder(), "https://unused.invalid", "test-key");
        }

        private void responds(int page, CategorySearchResponse response) {
            outcomes.put(page, response);
        }

        private void fails(int page, RuntimeException failure) {
            outcomes.put(page, failure);
        }

        @Override
        public CategorySearchResponse searchCafes(SearchRectangle rectangle, int page) {
            return outcomeFor(page);
        }

        @Override
        public CategorySearchResponse searchCafesByDistance(SearchCircle circle, int page) {
            calledCircles.add(circle);
            return outcomeFor(page);
        }

        private CategorySearchResponse outcomeFor(int page) {
            calledPages.add(page);
            Object outcome = outcomes.get(page);
            if (outcome instanceof RuntimeException failure) {
                throw failure;
            }
            if (outcome instanceof CategorySearchResponse response) {
                return response;
            }
            throw new AssertionError("page " + page + " 응답이 설정되지 않았다");
        }

        private List<Integer> calledPages() {
            return List.copyOf(calledPages);
        }

        private List<SearchCircle> calledCircles() {
            return List.copyOf(calledCircles);
        }
    }
}
