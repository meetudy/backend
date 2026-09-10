package com.example.demo.place.repository;

import com.example.demo.place.entity.CuratedPlace;
import com.example.demo.place.entity.PlaceVisibilityStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 승인된 자체 장소를 읽는다. 초기 역 연결 작업은 좌표가 있는 공개 장소만 대상으로 한다. */
public interface CuratedPlaceRepository extends JpaRepository<CuratedPlace, Long> {

    List<CuratedPlace> findByKakaoPlaceIdIn(java.util.Collection<String> ids);

    boolean existsByKakaoPlaceId(String kakaoPlaceId);

    // 메서드 이름을 Spring Data JPA가 WHERE 조건으로 변환한다.
    // APPROVED는 제안의 심사 상태이고, ACTIVE는 승인 장소의 현재 공개 상태다.
    List<CuratedPlace> findByVisibilityStatusAndLatitudeIsNotNullAndLongitudeIsNotNull(
            PlaceVisibilityStatus visibilityStatus);
}
