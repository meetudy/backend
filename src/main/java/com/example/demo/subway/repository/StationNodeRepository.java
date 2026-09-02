package com.example.demo.subway.repository;

import com.example.demo.subway.entity.StationNode;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * `station_nodes` 조회. 그래프와 장소 검색 중심점을 만드는 <b>부팅 단계에서만</b> 사용하고,
 * 요청 처리 중에는 조회하지 않는다 (CLAUDE.md §3-1).
 *
 * 구현 클래스를 우리가 만들지 않는다 — Spring Data JPA 가 부팅 때 이 인터페이스를 보고
 * 프록시 객체를 만들어 빈으로 등록한다. findAll(), findById() 같은 기본 메서드는
 * JpaRepository 가 이미 갖고 있다.
 *
 * 제네릭 두 개는 <엔티티 타입, 기본키 타입> 이다. StationNode 의 @Id 가 Integer 라 Integer.
 */
public interface StationNodeRepository extends JpaRepository<StationNode, Integer> {
}
