package com.example.demo.place.repository;

import com.example.demo.place.entity.CuratedPlace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** 승인된 자체 장소를 읽는다. 주변 검색은 현재 공개 상태와 좌표를 기준으로 한다. */
public interface CuratedPlaceRepository extends JpaRepository<CuratedPlace, Long> {
    java.util.Optional<CuratedPlace> findByPlaceIdentityId(Long id);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from CuratedPlace p where p.placeIdentity.id = :id")
    java.util.Optional<CuratedPlace> findIdentityForApproval(@Param("id") Long id);

    // 식별자까지 한 번에 로딩해 서비스가 트랜잭션 밖에서 DTO를 만들어도 안전하게 읽는다.
    @Query("select p from CuratedPlace p join fetch p.placeIdentity i where i.kakaoPlaceId in :ids")
    List<CuratedPlace> findByKakaoPlaceIdIn(@Param("ids") java.util.Collection<String> ids);

    @Query("select (count(p) > 0) from CuratedPlace p where p.placeIdentity.kakaoPlaceId = :kakaoPlaceId")
    boolean existsByKakaoPlaceId(@Param("kakaoPlaceId") String kakaoPlaceId);

    // 공통 식별자를 함께 읽어 트랜잭션 밖 목록 변환에서 추가 조회/N+1을 만들지 않는다.
    @Query("""
            select p from CuratedPlace p join fetch p.placeIdentity
            where p.visibilityStatus = com.example.demo.place.entity.PlaceVisibilityStatus.ACTIVE
              and p.latitude is not null and p.longitude is not null
            """)
    List<CuratedPlace> findActiveWithCoordinates();
}
