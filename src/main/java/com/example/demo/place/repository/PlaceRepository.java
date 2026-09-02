package com.example.demo.place.repository;

import com.example.demo.place.entity.Place;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 장소 캐시 저장소.
 *
 * 조회는 <b>항상 역 기준</b>이다. 그래서 교차 테이블을 두지 않고 행을 복제했다
 * (docs/erd.md §7) — 모든 조회에 조인이 붙는 것보다 중복 저장이 싸다.
 */
public interface PlaceRepository extends JpaRepository<Place, Long> {

    List<Place> findByStationNameOrderByTierAscIdAsc(String stationName);

    List<Place> findByStationNameAndTierOrderByIdAsc(String stationName, Byte tier);

    /**
     * 캐시 갱신 — 역 단위로 통째로 지우고 다시 넣는다.
     * 개별 수정을 하지 않으므로 갱신 이상(update anomaly)이 생기지 않는다.
     */
    long deleteByStationName(String stationName);
}
