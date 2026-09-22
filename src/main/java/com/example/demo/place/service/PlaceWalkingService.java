package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.client.KakaoWalkingClient;
import com.example.demo.place.search.StationSearchCenter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/** 서버가 확인한 역 중심점·공개 장소 좌표로 도보 경로를 조회한다. DB 쓰기나 시간 추정은 하지 않는다. */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class PlaceWalkingService {
    private final StationSearchCenter centers;
    private final PlaceDetailService details;
    private final KakaoWalkingClient walking;

    public PlaceWalkingService(StationSearchCenter centers, PlaceDetailService details, KakaoWalkingClient walking) {
        this.centers = centers;
        this.details = details;
        this.walking = walking;
    }

    public Result find(String stationName, Long placeId, String kakaoPlaceId) {
        if (stationName == null || stationName.isBlank()) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        String station = stationName.strip();
        StationSearchCenter.Coordinate start;
        try {
            start = centers.get(station);
        } catch (IllegalArgumentException error) {
            throw new BusinessException(ErrorCode.STATION_NOT_FOUND);
        }
        // 상세 서비스에서 식별자 검증·공개 상태 확인·외부 재검색을 마친 후 DTO를 받는다.
        var destination = details.find(placeId, kakaoPlaceId, station);
        if (!coordinate(destination.longitude(), 180) || !coordinate(destination.latitude(), 90)) {
            throw new BusinessException(ErrorCode.WALKING_ROUTE_UNAVAILABLE);
        }
        var route = walking.find(start.longitude(), start.latitude(), destination.longitude(), destination.latitude());
        var steps = route.legs().stream().flatMap(leg -> leg.steps().stream())
                .map(step -> new Step(step.properties().time(), step.properties().distance(),
                        step.properties().guidance(), step.path().points().stream().map(List::copyOf).toList()))
                .toList();
        return new Result(station, destination.placeId(), destination.kakaoPlaceId(),
                route.properties().totalTime(), route.properties().totalDistance(), steps);
    }

    private static boolean coordinate(BigDecimal value, int limit) {
        return value != null && value.abs().compareTo(BigDecimal.valueOf(limit)) <= 0;
    }

    /** 분 표시로 반올림하기 전 원래 소요초를 보존한다. 경로는 단계 순서대로 이어진다. */
    public record Result(String stationName, Long placeId, String kakaoPlaceId,
                         int durationSeconds, int distanceMeters, List<Step> steps) {}
    /** points의 각 좌표는 [경도, 위도] 순서다. 안내가 없으면 guidance는 null일 수 있다. */
    public record Step(int durationSeconds, int distanceMeters, String guidance, List<List<BigDecimal>> points) {}
}
