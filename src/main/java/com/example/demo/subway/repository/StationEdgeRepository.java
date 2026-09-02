package com.example.demo.subway.repository;

import com.example.demo.subway.entity.StationEdge;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * `station_edges` 조회. 역시 부팅 시 findAll() 한 번뿐이다.
 *
 * StationEdge 의 @Id 는 Long 이라 두 번째 제네릭이 Long 이다.
 * (StationNodeRepository 는 Integer — 엔티티마다 다르다.)
 */
public interface StationEdgeRepository extends JpaRepository<StationEdge, Long> {
}
