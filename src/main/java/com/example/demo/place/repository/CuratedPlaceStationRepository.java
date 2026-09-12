package com.example.demo.place.repository;

import com.example.demo.place.entity.CuratedPlaceStation;
import com.example.demo.place.entity.CuratedPlaceStationId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** 장소-역 연결을 저장하고, 합의된 800m 범위의 공개 장소를 거리순으로 조회한다. */
public interface CuratedPlaceStationRepository
        extends JpaRepository<CuratedPlaceStation, CuratedPlaceStationId> {

    /**
     * 역 주변 공개 장소를 조회한다. JPQL은 테이블/컬럼 대신 Java 엔티티/필드 이름을 사용한다.
     *
     * <p><b>왜 JOIN FETCH인가?</b> 연결 엔티티에는 역과 거리만 있고, 추천 화면에 필요한
     * 카페 이름·주소·시설 정보는 CuratedPlace에 있다. 연결의 curatedPlace는 LAZY로 설정돼
     * 있어, 보통은 카페 정보의 로딩을 실제 사용 시점까지 미룬다.</p>
     *
     * <p>연결만 조회한 뒤 각 카페의 이름을 읽으면, 아직 로딩되지 않은 서로 다른 카페 5곳의 경우
     * 목록 조회 1번 + 카페별 조회 5번 = 총 6번의 SQL이 실행될 수 있다.
     * 이처럼 목록 조회 뒤 항목마다 추가 조회가 생기는 현상을 N+1 문제라고 한다.</p>
     *
     * <p>일반 JOIN은 연결된 카페의 공개 상태 등을 조건으로 검사할 수 있지만,
     * 카페 객체까지 함께 로딩하라고 지정하지는 않는다. JOIN FETCH는 연결과 카페 정보를
     * 한 번의 SQL로 함께 로딩해, 이후 이름·시설값을 읽을 때 추가 조회가 필요 없게 한다.
     * 기본 LAZY 설정은 유지하고, 카페 정보가 반드시 필요한 이 조회에서만 함께 가져온다.</p>
     *
     * <p>연결 생성 후 숨겨지거나 좌표가 제거된 장소도 조회 시 다시 걸러낸다.</p>
     */
    @Query("""
            select link from CuratedPlaceStation link
            join fetch link.curatedPlace place
            join fetch place.placeIdentity
            where link.id.stationName = :stationName
              and link.straightLineDistanceMeters <= 800
              and place.visibilityStatus = com.example.demo.place.entity.PlaceVisibilityStatus.ACTIVE
              and place.latitude is not null
              and place.longitude is not null
            order by link.straightLineDistanceMeters asc, place.id asc
            """)
    List<CuratedPlaceStation> findActiveWithin800Meters(@Param("stationName") String stationName);

    // 재계산 서비스에서 기존 연결과 비교해 갱신·추가·제거할 때 사용한다.
    List<CuratedPlaceStation> findByIdCuratedPlaceId(Long curatedPlaceId);
}
