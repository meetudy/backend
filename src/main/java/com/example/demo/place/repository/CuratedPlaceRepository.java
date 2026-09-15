package com.example.demo.place.repository;

import com.example.demo.place.entity.CuratedPlace;
import com.example.demo.place.entity.PlaceVisibilityStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** 승인된 자체 장소를 읽는다. 초기 역 연결 작업은 좌표가 있는 공개 장소만 대상으로 한다. */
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

    // 메서드 이름을 Spring Data JPA가 WHERE 조건으로 변환한다.
    // APPROVED는 제안의 심사 상태이고, ACTIVE는 승인 장소의 현재 공개 상태다.
    List<CuratedPlace> findByVisibilityStatusAndLatitudeIsNotNullAndLongitudeIsNotNull(
            PlaceVisibilityStatus visibilityStatus);
}
