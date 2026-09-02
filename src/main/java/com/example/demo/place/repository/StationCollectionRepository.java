package com.example.demo.place.repository;

import com.example.demo.place.entity.StationCollection;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 수집 이력 저장소. PK 가 역명이라 {@code findById(stationName)} 이 곧 조회다.
 *
 * <b>이 행이 있는지가 캐시 히트/미스 판정이다.</b>
 * place 행 수로 판정하면 "수집했는데 0개"인 역을 매번 다시 수집한다.
 */
public interface StationCollectionRepository extends JpaRepository<StationCollection, String> {
}
