package com.example.demo.place.entity;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/**
 * 자체 장소와 가까운 논리 역을 잇는 연결 엔티티.
 *
 * 관계 자체의 독립 수명이나 외부 참조자가 없으므로 별도 대리키를 만들지 않고
 * {@code (curated_place_id, station_name)}를 기본키로 사용한다. 저장한 거리는 도보시간이
 * 아니라 Haversine 직선거리이며, 장소를 1km 밖이라는 이유만으로 삭제하는 기준은 아니다.
 */
@Entity
@Table(name = "curated_place_station")
public class CuratedPlaceStation {

    @EmbeddedId
    private CuratedPlaceStationId id;

    /**
     * 복합키의 curatedPlaceId와 같은 curated_place_id 컬럼을 사용한다.
     * @MapsId가 두 매핑을 하나로 묶어 Hibernate의 중복 컬럼 오류를 막는다.
     */
    @MapsId("curatedPlaceId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "curated_place_id", nullable = false)
    private CuratedPlace curatedPlace;

    @Column(name = "straight_line_distance_meters", nullable = false)
    private Integer straightLineDistanceMeters;

    /** JPA 전용. 애플리케이션에서는 {@link #link}를 사용한다. */
    protected CuratedPlaceStation() {
    }

    public static CuratedPlaceStation link(
            CuratedPlace curatedPlace,
            String stationName,
            int straightLineDistanceMeters
    ) {
        validateDistance(straightLineDistanceMeters);

        CuratedPlaceStation link = new CuratedPlaceStation();
        link.id = new CuratedPlaceStationId(curatedPlace.getId(), stationName);
        link.curatedPlace = curatedPlace;
        link.straightLineDistanceMeters = straightLineDistanceMeters;
        return link;
    }

    /** 좌표를 다시 확인했을 때 관계를 새로 만들지 않고 거리만 갱신한다. */
    public void updateDistance(int straightLineDistanceMeters) {
        validateDistance(straightLineDistanceMeters);
        this.straightLineDistanceMeters = straightLineDistanceMeters;
    }

    private static void validateDistance(int straightLineDistanceMeters) {
        if (straightLineDistanceMeters < 0) {
            throw new BusinessException(
                    ErrorCode.INVALID_PARAMETER,
                    "직선거리는 0 이상이어야 한다: " + straightLineDistanceMeters
            );
        }
    }

    public CuratedPlaceStationId getId()          { return id; }
    public CuratedPlace getCuratedPlace()         { return curatedPlace; }
    public String getStationName()                { return id.getStationName(); }
    public Integer getStraightLineDistanceMeters() { return straightLineDistanceMeters; }
}
