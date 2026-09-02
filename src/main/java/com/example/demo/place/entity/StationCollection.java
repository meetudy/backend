package com.example.demo.place.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 역 하나에 대한 <b>장소 수집 이력</b>.
 *
 * <h3>왜 이 테이블이 필요한가 — "0개"와 "안 했음"은 다르다</h3>
 * <pre>
 *   그 역의 place 행이 0개다
 *      → 아직 수집 안 한 건가?
 *      → 수집했는데 주변에 아무것도 없었던 건가?
 * </pre>
 * 구분이 안 되면 <b>빈 역을 매 요청마다 다시 수집한다.</b> Kakao 호출이 계속 나가고
 * 부하 테스트에서 그대로 드러난다.
 *
 * <h3>대리키를 두지 않았다</h3>
 * 역명이 자연키이고 행이 658개를 넘지 않는다. {@code id} 를 따로 두면
 * {@code place} 가 참조할 때 역명 대신 그 id 를 들고 다녀야 해서 오히려 번거롭다.
 *
 * <h3>논리 모델에서는 이게 테이블이 아니다</h3>
 * {@code STATION} 엔티티의 속성({@code collected_at}, {@code place_count})이다.
 * 붙일 {@code station} 테이블이 없어서 별도 테이블이 됐다 (docs/erd.md).
 */
@Entity
@Table(name = "station_collection")
public class StationCollection {

    @Id
    @Column(name = "station_name", length = 50)
    private String stationName;

    @Column(name = "collected_at", nullable = false)
    private LocalDateTime collectedAt;

    /**
     * 논리적으로는 {@code place} 를 세면 나오는 <b>파생값</b>이다.
     * 매 요청마다 {@code COUNT(*)} 하지 않으려고 저장한다.
     */
    @Column(name = "place_count", nullable = false)
    private int placeCount;

    protected StationCollection() {
    }

    /**
     * 수집을 시작할 때 만든다. <b>place 를 저장하기 전에 이 행이 먼저 있어야 한다</b> —
     * {@code place.station_name} 이 이 테이블을 FK 로 참조하기 때문이다.
     */
    public static StationCollection start(String stationName) {
        StationCollection sc = new StationCollection();
        sc.stationName = stationName;
        sc.collectedAt = LocalDateTime.now();
        sc.placeCount = 0;
        return sc;
    }

    /** 수집이 끝난 뒤 결과를 기록한다. 0 개여도 기록한다 — 그게 이 테이블의 존재 이유다. */
    public void recordResult(int placeCount) {
        this.collectedAt = LocalDateTime.now();
        this.placeCount = placeCount;
    }

    /** 캐시가 만료됐는가. TTL 정책은 서비스가 정한다 (M5 에서 확정). */
    public boolean isStaleAt(LocalDateTime now, java.time.Duration ttl) {
        return collectedAt.plus(ttl).isBefore(now);
    }

    public String getStationName()        { return stationName; }
    public LocalDateTime getCollectedAt() { return collectedAt; }
    public int getPlaceCount()            { return placeCount; }
}
