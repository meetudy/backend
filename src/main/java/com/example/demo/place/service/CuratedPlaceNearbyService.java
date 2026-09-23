package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.CuratedPlace;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.subway.engine.StationIndex;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/** 공개 장소의 현재 좌표로 역 중심 800m 이내 후보를 계산한다. 파생 연결은 저장하지 않는다. */
@Service
public class CuratedPlaceNearbyService {
    private final CuratedPlaceRepository places;
    private final StationIndex stations;
    private final StationSearchCenter centers;

    public CuratedPlaceNearbyService(CuratedPlaceRepository places, StationIndex stations,
                                     StationSearchCenter centers) {
        this.places = places;
        this.stations = stations;
        this.centers = centers;
    }

    // 조회마다 현재 공개 상태·좌표를 읽어 승인/좌표 수정 직후에도 재구축 없이 반영한다.
    @Transactional(readOnly = true)
    public List<NearbyPlace> findNearby(String stationName) {
        if (stationName == null || !stations.names().contains(stationName)) {
            throw new BusinessException(ErrorCode.STATION_NOT_FOUND);
        }
        var center = centers.get(stationName);
        return places.findActiveWithCoordinates().stream()
                .map(place -> new NearbyPlace(place, PlaceDistance.meters(
                        place.getLatitude().doubleValue(), place.getLongitude().doubleValue(),
                        center.latitude().doubleValue(), center.longitude().doubleValue())))
                .filter(candidate -> candidate.distanceMeters() <= 800)
                .sorted(Comparator.comparingInt(NearbyPlace::distanceMeters)
                        .thenComparing(candidate -> candidate.place().getId()))
                .toList();
    }

    /** 현재 요청에서만 쓰는 계산 결과이며 DB 엔티티나 외부 API 응답이 아니다. */
    public record NearbyPlace(CuratedPlace place, int distanceMeters) {}
}
