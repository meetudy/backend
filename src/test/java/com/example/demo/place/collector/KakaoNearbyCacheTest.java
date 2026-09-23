package com.example.demo.place.collector;

import com.example.demo.place.client.KakaoLocalClient;
import com.example.demo.place.client.KakaoLocalClient.CategorySearchResponse;
import com.example.demo.place.client.KakaoLocalClient.KakaoPlace;
import com.example.demo.place.client.KakaoLocalClient.Meta;
import com.example.demo.place.client.KakaoLocalClient.SearchCircle;
import com.example.demo.place.client.KakaoLocalClient.SearchRectangle;
import com.github.benmanes.caffeine.cache.Cache;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 역할: 외부 통신 없이 검색 재사용·만료·동시 로딩·실패 복구·용량 상한을 검증한다. */
class KakaoNearbyCacheTest {
    private final KakaoLocalClient client = mock(KakaoLocalClient.class);
    private final AtomicLong nanos = new AtomicLong();
    private final KakaoPlaceCollector collector = new KakaoPlaceCollector(client, nanos::get);
    private final SearchCircle circle = new SearchCircle(127.0, 37.5, 800);

    @Test void fourConsumersShareThreePagesInsteadOfTwelveCalls() {
        when(client.searchCafesByDistance(circle, 1)).thenReturn(page(false, "1"));
        when(client.searchCafesByDistance(circle, 2)).thenReturn(page(false, "2"));
        when(client.searchCafesByDistance(circle, 3)).thenReturn(page(true, "3"));
        var first = collector.collectByDistance(circle);
        for (int i = 0; i < 3; i++) assertSame(first, collector.collectByDistance(circle));
        assertEquals(List.of("1", "2", "3"), first.stream().map(KakaoPlace::id).toList());
        assertThrows(UnsupportedOperationException.class, () -> first.clear());
        verify(client).searchCafesByDistance(circle, 1);
        verify(client).searchCafesByDistance(circle, 2);
        verify(client).searchCafesByDistance(circle, 3);
        verifyNoMoreInteractions(client);
    }

    @Test void expiresOneMinuteAfterLoadingCompletesAndReadsDoNotExtendIt() {
        when(client.searchCafesByDistance(circle, 1)).thenAnswer(invocation -> {
            nanos.addAndGet(Duration.ofSeconds(30).toNanos());
            return page(true, "1");
        });
        var first = collector.collectByDistance(circle); // 완료 시각: 30초
        nanos.set(Duration.ofSeconds(89).toNanos());
        assertSame(first, collector.collectByDistance(circle));
        nanos.set(Duration.ofSeconds(90).toNanos());
        assertNotSame(first, collector.collectByDistance(circle));
        verify(client, times(2)).searchCafesByDistance(circle, 1);
    }

    @Test void coordinatesAndRadiusSeparateEntries() {
        when(client.searchCafesByDistance(any(), eq(1))).thenReturn(page(true, "1"));
        var keys = List.of(circle, new SearchCircle(127.1, 37.5, 800),
                new SearchCircle(127.0, 37.6, 800), new SearchCircle(127.0, 37.5, 900));
        for (var key : keys) {
            collector.collectByDistance(key);
            collector.collectByDistance(key);
            verify(client).searchCafesByDistance(key, 1);
        }
        verifyNoMoreInteractions(client);
    }

    @Test void partialFailureIsNotCachedAndRetryStartsAtPageOne() {
        var failure = new IllegalStateException("test upstream failure");
        when(client.searchCafesByDistance(circle, 1)).thenReturn(page(false, "1"));
        when(client.searchCafesByDistance(circle, 2)).thenThrow(failure).thenReturn(page(true, "2"));
        assertSame(failure, assertThrows(IllegalStateException.class, () -> collector.collectByDistance(circle)));
        var recovered = collector.collectByDistance(circle);
        assertEquals(2, recovered.size());
        assertSame(recovered, collector.collectByDistance(circle));
        verify(client, times(2)).searchCafesByDistance(circle, 1);
        verify(client, times(2)).searchCafesByDistance(circle, 2);
    }

    @Test void expiredResultIsNotServedWhenRefreshFails() {
        when(client.searchCafesByDistance(circle, 1)).thenReturn(page(true, "1"))
                .thenThrow(new IllegalStateException("test failure")).thenReturn(page(true, "2"));
        collector.collectByDistance(circle);
        nanos.set(Duration.ofMinutes(1).toNanos());
        assertThrows(IllegalStateException.class, () -> collector.collectByDistance(circle));
        assertEquals("2", collector.collectByDistance(circle).getFirst().id());
    }

    @Test void concurrentRequestsShareOneSuccessfulLoad() throws Exception {
        var ready = new CountDownLatch(8);
        var start = new CountDownLatch(1);
        var loading = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        when(client.searchCafesByDistance(circle, 1)).thenAnswer(invocation -> {
            loading.countDown();
            assertTrue(finish.await(5, TimeUnit.SECONDS));
            return page(true, "1");
        });
        try (var pool = Executors.newFixedThreadPool(8)) {
            var jobs = new ArrayList<Future<List<KakaoPlace>>>();
            for (int i = 0; i < 8; i++) jobs.add(pool.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return collector.collectByDistance(circle);
            }));
            try {
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                start.countDown();
                assertTrue(loading.await(5, TimeUnit.SECONDS));
            } finally {
                start.countDown();
                finish.countDown();
            }
            var first = jobs.getFirst().get(5, TimeUnit.SECONDS);
            for (var job : jobs) assertSame(first, job.get(5, TimeUnit.SECONDS));
        }
        verify(client).searchCafesByDistance(circle, 1);
    }

    @Test void maintenanceBoundsRetainedSearchAreasTo256() {
        when(client.searchCafesByDistance(any(), eq(1))).thenReturn(page(true, "1"));
        for (int i = 0; i < 300; i++) collector.collectByDistance(new SearchCircle(127.0, 37.5, 800 + i));
        // 관리 작업을 기다리는 대신 직접 완료시켜 라이브러리의 비동기 정리 시점과 테스트를 분리한다.
        var cache = (Cache<?, ?>) ReflectionTestUtils.getField(collector, "nearby");
        assertNotNull(cache);
        cache.cleanUp();
        assertTrue(cache.estimatedSize() <= 256);
    }

    @Test void rectangleExperimentDoesNotUseNearbyCache() {
        var rectangle = new SearchRectangle(126.9, 37.4, 127.0, 37.5);
        when(client.searchCafes(rectangle, 1)).thenReturn(page(true, "1"));
        collector.collect(rectangle);
        collector.collect(rectangle);
        verify(client, times(2)).searchCafes(rectangle, 1);
    }

    private static CategorySearchResponse page(boolean end, String id) {
        return new CategorySearchResponse(new Meta(1, 1, end), List.of(new KakaoPlace(id, "테스트 카페",
                "카페", "CE7", "카페", "", "테스트 주소", "테스트 주소", "127.0", "37.5", "", "")));
    }
}
