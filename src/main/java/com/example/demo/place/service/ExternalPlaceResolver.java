package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.client.KakaoLocalClient.KakaoPlace;
import com.example.demo.place.client.KakaoLocalClient.SearchCircle;
import com.example.demo.place.collector.KakaoPlaceCollector;
import com.example.demo.place.search.StationSearchCenter;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * 역 주변 검색으로 외부 장소 ID와 정확히 일치하는 기본정보·좌표를 확보한다.
 * 목록과 같은 800m·최대 3페이지와 완료 후 1분 메모리 캐시를 공유한다. DB·로그에는 보관하지 않는다.
 * DB 쓰기 트랜잭션을 시작하기 전에 호출해야 하며, 공개 상태 검사는 후속 서비스의 책임이다.
 */
@Service
public class ExternalPlaceResolver {
    private static final int RADIUS_METERS = 800;
    private final KakaoPlaceCollector collector;
    private final StationSearchCenter centers;

    public ExternalPlaceResolver(KakaoPlaceCollector collector, StationSearchCenter centers) {
        this.collector = collector;
        this.centers = centers;
    }

    public ResolvedPlace resolve(String stationName, String kakaoPlaceId) {
        if (stationName == null || stationName.isBlank()
                || kakaoPlaceId == null || !kakaoPlaceId.matches("[1-9][0-9]{0,31}")) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        StationSearchCenter.Coordinate center;
        try {
            center = centers.get(stationName.strip());
        } catch (IllegalArgumentException error) {
            throw new BusinessException(ErrorCode.STATION_NOT_FOUND);
        }

        List<KakaoPlace> candidates;
        try {
            candidates = collector.collectByDistance(new SearchCircle(
                    center.longitude().doubleValue(), center.latitude().doubleValue(), RADIUS_METERS));
        } catch (RuntimeException error) {
            // 응답 원문·외부 URL을 오류 메시지에 복사하지 않는다.
            throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
        }
        if (candidates == null || candidates.stream().anyMatch(p -> p == null || p.id() == null)) {
            throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
        }
        KakaoPlace selected = candidates.stream().filter(p -> kakaoPlaceId.equals(p.id()))
                .findFirst().orElseThrow(() -> new BusinessException(ErrorCode.PLACE_NOT_IN_SEARCH_RESULTS));
        BigDecimal latitude;
        BigDecimal longitude;
        try {
            latitude = new BigDecimal(selected.y());
            longitude = new BigDecimal(selected.x());
            if (latitude.abs().compareTo(BigDecimal.valueOf(90)) > 0
                    || longitude.abs().compareTo(BigDecimal.valueOf(180)) > 0
                    || selected.place_name() == null || selected.place_name().isBlank()) {
                throw new IllegalArgumentException("Invalid external place");
            }
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
        }
        // 카카오의 반경 판정만 믿지 않고 목록과 동일한 거리 함수로 경계를 재확인한다.
        int distance = CuratedPlaceStationService.distanceMeters(latitude.doubleValue(), longitude.doubleValue(),
                center.latitude().doubleValue(), center.longitude().doubleValue());
        if (distance > RADIUS_METERS) {
            throw new BusinessException(ErrorCode.PLACE_NOT_IN_SEARCH_RESULTS);
        }
        String address = selected.road_address_name() == null || selected.road_address_name().isBlank()
                ? selected.address_name() : selected.road_address_name();
        return new ResolvedPlace(kakaoPlaceId, selected.place_name(), address, latitude, longitude,
                "https://place.map.kakao.com/" + kakaoPlaceId);
    }

    /** 현재 요청 처리 중에만 사용한다. 장소 확인은 방문 인증이나 현재 영업 보장이 아니다. */
    public record ResolvedPlace(String kakaoPlaceId, String name, String address,
                                BigDecimal latitude, BigDecimal longitude, String placeUrl) {}
}
