package com.example.demo.place.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

/**
 * 자체 장소와 논리 역 연결의 복합 기본키.
 *
 * JPA 복합키는 영속성 컨텍스트에서 같은 행인지 비교할 수 있도록 {@link Serializable}과
 * 값 기반 {@link #equals(Object)}·{@link #hashCode()} 구현이 필요하다.
 */
@Embeddable
public class CuratedPlaceStationId implements Serializable {

    @Column(name = "curated_place_id", nullable = false)
    private Long curatedPlaceId;

    /** 메모리 StationIndex의 논리 역 이름이며 참조할 물리 역 테이블이 없어 FK는 걸지 않는다. */
    @Column(name = "station_name", nullable = false, length = 50)
    private String stationName;

    /** JPA 전용. */
    protected CuratedPlaceStationId() {
    }

    public CuratedPlaceStationId(Long curatedPlaceId, String stationName) {
        this.curatedPlaceId = curatedPlaceId;
        this.stationName = stationName;
    }

    public Long getCuratedPlaceId() { return curatedPlaceId; }
    public String getStationName()  { return stationName; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof CuratedPlaceStationId that)) return false;
        return Objects.equals(curatedPlaceId, that.curatedPlaceId)
                && Objects.equals(stationName, that.stationName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(curatedPlaceId, stationName);
    }
}
