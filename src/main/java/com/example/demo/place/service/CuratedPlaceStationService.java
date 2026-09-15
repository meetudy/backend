package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.repository.CuratedPlaceStationRepository;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.subway.engine.StationIndex;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** 기존 승인 장소의 역 연결을 재계산하고, 800m 공개 장소 조회를 제공한다. */
@Service
public class CuratedPlaceStationService {
    private static final int RADIUS_METERS = 800;
    /** 수정 장소의 연결만 갱신한다. 같은 키는 UPDATE하여 삭제 후 INSERT 충돌을 피한다. */
    @Transactional
    public void reconnect(CuratedPlace place) {
        Map<CuratedPlaceStationId, CuratedPlaceStation> remaining = new HashMap<>();
        links.findByIdCuratedPlaceId(place.getId()).forEach(link -> remaining.put(link.getId(),link));
        for (String station : stations.names()) {
            var center = centers.get(station);
            int distance = distanceMeters(place.getLatitude().doubleValue(),place.getLongitude().doubleValue(),
                    center.latitude().doubleValue(),center.longitude().doubleValue());
            if (distance > RADIUS_METERS) continue;
            var existing = remaining.remove(new CuratedPlaceStationId(place.getId(),station));
            if (existing == null) links.save(CuratedPlaceStation.link(place,station,distance));
            else existing.updateDistance(distance);
        }
        links.deleteAll(remaining.values());
        links.flush();
    }
    /** 새로 승인된 장소 하나의 연결만 추가한다. 승인 트랜잭션에 참여한다. */
    @Transactional
    public void connectNew(CuratedPlace place) {
        if (place.getLatitude() == null || place.getLongitude() == null) return;
        for (String station : stations.names()) {
            var center = centers.get(station);
            int distance = distanceMeters(place.getLatitude().doubleValue(),place.getLongitude().doubleValue(),
                    center.latitude().doubleValue(),center.longitude().doubleValue());
            if (distance <= RADIUS_METERS) links.save(CuratedPlaceStation.link(place,station,distance));
        }
    }
    private final CuratedPlaceRepository places;
    private final CuratedPlaceStationRepository links;
    private final StationIndex stations;
    private final StationSearchCenter centers;

    public CuratedPlaceStationService(CuratedPlaceRepository places, CuratedPlaceStationRepository links,
                                     StationIndex stations, StationSearchCenter centers) {
        this.places = places;
        this.links = links;
        this.stations = stations;
        this.centers = centers;
    }

    /**
     * 초기 시드용 명시적 재구축. 관리자 쓰기 작업과 동시에 실행하지 않는다.
     * 한 트랜잭션이므로 저장 실패 시 갱신과 삭제도 함께 취소한다.
     * 기존 행은 갱신하고 새 행만 추가해 반복 실행해도 중복이 생기지 않는다.
     * 향후 승인/좌표 수정 서비스에서의 개별 갱신은 별도 연결해야 한다.
     */
    @Transactional
    public int rebuildAll() {
        Map<CuratedPlaceStationId, CuratedPlaceStation> remaining = new HashMap<>();
        links.findAll().forEach(link -> remaining.put(link.getId(), link));
        List<CuratedPlaceStation> additions = new ArrayList<>();
        int count = 0;
        for (CuratedPlace place : places.findByVisibilityStatusAndLatitudeIsNotNullAndLongitudeIsNotNull(
                PlaceVisibilityStatus.ACTIVE)) {
            for (String station : stations.names()) {
                var center = centers.get(station);
                int distance = distanceMeters(place.getLatitude().doubleValue(), place.getLongitude().doubleValue(),
                        center.latitude().doubleValue(), center.longitude().doubleValue());
                if (distance > RADIUS_METERS) continue;
                var id = new CuratedPlaceStationId(place.getId(), station);
                var existing = remaining.remove(id);
                if (existing == null) additions.add(CuratedPlaceStation.link(place, station, distance));
                else existing.updateDistance(distance); // 관리 중인 엔티티 변경은 커밋 시 UPDATE된다(변경 감지).
                count++;
            }
        }
        links.deleteAll(remaining.values()); // 범위 밖·비공개·좌표 제거·사라진 역의 낡은 연결 정리.
        links.saveAll(additions);
        links.flush();
        return count;
    }

    /** 조회 전용 트랜잭션으로 의도를 명시하고 불필요한 변경 추적 부담을 줄인다. */
    @Transactional(readOnly = true)
    public List<CuratedPlaceStation> findNearby(String stationName) {
        // 저장 키는 별칭이 아닌 StationIndex의 대표 이름이다.
        if (stationName == null || !stations.names().contains(stationName)) {
            throw new BusinessException(ErrorCode.STATION_NOT_FOUND);
        }
        return links.findActiveWithin800Meters(stationName);
    }

    /** 평균 지구 반지름 6,371km의 Haversine 직선거리. 도보 거리나 출입구 거리가 아니다. */
    static int distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.pow(Math.sin(dLon / 2), 2);
        double meters = 6371000 * 2 * Math.asin(Math.sqrt(Math.min(1, Math.max(0, a))));
        // 800.1m를 800m로 저장하면 조회 조건을 통과하므로 반올림 대신 올림한다.
        return (int) Math.ceil(meters);
    }
}
