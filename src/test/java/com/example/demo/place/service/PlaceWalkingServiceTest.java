package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.client.KakaoWalkingClient;
import com.example.demo.place.dto.PlaceDetailResponse;
import com.example.demo.place.search.StationSearchCenter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.aop.framework.ProxyFactory;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 도보 연결의 좌표 순서·식별자 전달·오류 전파·시간 보존과 트랜잭션 설정을 검증한다. */
class PlaceWalkingServiceTest {
    private final StationSearchCenter centers = mock(StationSearchCenter.class);
    private final PlaceDetailService details = mock(PlaceDetailService.class);
    private final KakaoWalkingClient walking = mock(KakaoWalkingClient.class);
    private final PlaceWalkingService service = new PlaceWalkingService(centers, details, walking);
    private final BigDecimal lat = new BigDecimal("37.5"), lon = new BigDecimal("127.1");

    @BeforeEach void setup() {
        when(centers.get("강남")).thenReturn(new StationSearchCenter.Coordinate(new BigDecimal("37"), new BigDecimal("127")));
    }

    private PlaceDetailResponse destination(Long id, BigDecimal latitude) {
        return new PlaceDetailResponse(id, "123", "장소", "주소", latitude, lon, null,
                List.of(), null, null, null, 0);
    }

    private void route() {
        var first = new KakaoWalkingClient.Step(new KakaoWalkingClient.StepProperties(100, 60, "출구 방향"),
                new KakaoWalkingClient.Path(List.of(List.of(lon, lat))));
        var second = new KakaoWalkingClient.Step(new KakaoWalkingClient.StepProperties(207, 234, "도착"),
                new KakaoWalkingClient.Path(List.of(List.of(lon, lat))));
        when(walking.find(new BigDecimal("127"), new BigDecimal("37"), lon, lat))
                .thenReturn(new KakaoWalkingClient.Route(new KakaoWalkingClient.Properties(307, 294),
                        List.of(new KakaoWalkingClient.Leg(List.of(first)), new KakaoWalkingClient.Leg(List.of(second)))));
    }

    @Test void ownPlaceUsesServerCoordinatesAndPreservesTimeAndStepOrder() {
        when(details.find(7L, null, "강남")).thenReturn(destination(7L, lat));
        route();
        var result = service.find(" 강남 ", 7L, null);
        assertEquals(294, result.durationSeconds());
        assertEquals(307, result.distanceMeters());
        assertEquals(7L, result.placeId());
        assertEquals(List.of("출구 방향", "도착"), result.steps().stream().map(PlaceWalkingService.Step::guidance).toList());
        assertEquals(List.of(lon, lat), result.steps().getFirst().points().getFirst());
        verify(walking, times(1)).find(new BigDecimal("127"), new BigDecimal("37"), lon, lat);
    }

    @Test void externalSelectorPassesStationAndDoesNotInventCommonId() {
        when(details.find(null, "123", "강남")).thenReturn(destination(null, lat));
        route();
        assertNull(service.find("강남", null, "123").placeId());
        verify(details).find(null, "123", "강남");
    }

    @ParameterizedTest @NullAndEmptySource @ValueSource(strings = {" ", "\t"})
    void missingStationFailsBeforeLookup(String station) {
        assertEquals(ErrorCode.INVALID_PARAMETER, assertThrows(BusinessException.class,
                () -> service.find(station, 7L, null)).getErrorCode());
        verifyNoInteractions(details, walking);
    }

    @Test void unknownStationFailsBeforePlaceLookup() {
        when(centers.get("없는역")).thenThrow(new IllegalArgumentException());
        assertEquals(ErrorCode.STATION_NOT_FOUND, assertThrows(BusinessException.class,
                () -> service.find("없는역", 7L, null)).getErrorCode());
        verifyNoInteractions(details, walking);
    }

    @Test void hiddenPlaceCannotTriggerWalkingCall() {
        when(details.find(7L, null, "강남")).thenThrow(new BusinessException(ErrorCode.PLACE_NOT_AVAILABLE));
        assertEquals(ErrorCode.PLACE_NOT_AVAILABLE, assertThrows(BusinessException.class,
                () -> service.find("강남", 7L, null)).getErrorCode());
        verifyNoInteractions(walking);
    }

    @ParameterizedTest @NullAndEmptySource @ValueSource(strings = {"91", "-91"})
    void missingOrInvalidCoordinatesDoNotBecomeEstimatedTime(String value) {
        when(details.find(7L, null, "강남")).thenReturn(destination(7L,
                value == null || value.isEmpty() ? null : new BigDecimal(value)));
        assertEquals(ErrorCode.WALKING_ROUTE_UNAVAILABLE, assertThrows(BusinessException.class,
                () -> service.find("강남", 7L, null)).getErrorCode());
        verifyNoInteractions(walking);
    }

    @Test void providerErrorIsPropagatedWithoutRetry() {
        when(details.find(7L, null, "강남")).thenReturn(destination(7L, lat));
        when(walking.find(any(), any(), any(), any())).thenThrow(new BusinessException(ErrorCode.WALKING_ROUTE_UNAVAILABLE));
        assertThrows(BusinessException.class, () -> service.find("강남", 7L, null));
        verify(walking, times(1)).find(any(), any(), any(), any());
    }

    @Test void springProxyRequestsTransactionSuspension() {
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> {
            org.springframework.transaction.TransactionDefinition definition = call.getArgument(0);
            assertEquals(org.springframework.transaction.TransactionDefinition.PROPAGATION_NOT_SUPPORTED, definition.getPropagationBehavior());
            return new org.springframework.transaction.support.SimpleTransactionStatus();
        });
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var factory = new ProxyFactory(service);
        factory.addAdvice(interceptor);
        when(details.find(7L, null, "강남")).thenReturn(destination(7L, lat));
        route();
        ((PlaceWalkingService) factory.getProxy()).find("강남", 7L, null);
        verify(manager).getTransaction(any());
        verify(manager).commit(any());
    }
}
