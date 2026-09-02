package com.example.demo.subway.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * `station_nodes` 한 행 = 노드 하나 = <b>(역, 노선) 쌍</b>.
 *
 * "역"이 아니다. 상봉역은 7호선·경춘선·경의중앙선 세 행으로 쪼개져 있다.
 * 그래서 이 테이블은 801행이지만 실제 역은 658개다 (CLAUDE.md §3-5).
 *
 * 이 엔티티는 부팅 시 그래프와 {@code StationSearchCenter}를 만들 때만 읽힌다.
 * 요청 처리 중에는 다시 조회하지 않는다 (§3-1).
 *
 * 컬럼 이름은 ETL 산출물 그대로다 — ERD 확정(M2) 전에 바꾸면 ETL 을 재생성할 때마다
 * 손으로 고쳐야 한다 (§6 M1 결정, 2026-08-23).
 */
@Entity
@Table(name = "station_nodes")
public class StationNode {

    // @GeneratedValue 가 없다. DB 가 만들어주는 값이 아니라 ETL 이 붙여둔 값이라
    // INSERT 할 때 이미 정해져 있다. AUTO_INCREMENT 가 아닌 것도 그래서다.
    @Id
    private Integer id;

    @Column(name = "station_name", nullable = false, length = 50)
    private String stationName;

    @Column(name = "line_no", nullable = false, length = 30)
    private String lineNo;

    /** 전국도시철도역사정보 표준데이터의 역번호. 원본으로 되짚기 위한 것. */
    @Column(name = "station_code", length = 12)
    private String stationCode;

    /**
     * 서울교통공사 시각표의 역사코드. 1~9호선 458개만 있다.
     * '0150' 처럼 앞이 0으로 채워진 문자열이라 <b>절대 숫자 타입으로 쓰면 안 된다.</b>
     */
    @Column(name = "timetable_code", columnDefinition = "CHAR(4)")
    private String timetableCode;

    // DECIMAL(10,7) → BigDecimal. double 로 받으면 좌표에 미세한 오차가 섞인다.
    // M5의 StationSearchCenter가 검색·지도 카메라 중심점을 계산할 때 쓴다.
    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    /** ETL 이 "지원 대상"으로 표시한 노드인지. 지금은 전부 true 다. */
    @Column(name = "is_supported")
    private boolean supported;

    /**
     * JPA 전용 기본 생성자.
     *
     * Hibernate 는 조회 결과로 객체를 만들 때 리플렉션으로 <b>빈 객체를 먼저 만들고</b>
     * 필드를 하나씩 채운다. 그래서 인자 없는 생성자가 반드시 있어야 한다.
     * {@code protected} 로 두는 이유는 <b>우리 코드에서는 못 쓰게</b> 하려는 것이다 —
     * 필드가 전부 null 인 반쪽짜리 객체를 실수로 만들 일이 없어진다.
     * (Hibernate 는 같은 패키지가 아니어도 리플렉션으로 접근하므로 상관없다.)
     */
    protected StationNode() {
    }

    public Integer getId()            { return id; }
    public String getStationName()    { return stationName; }
    public String getLineNo()         { return lineNo; }
    public String getStationCode()    { return stationCode; }
    public String getTimetableCode()  { return timetableCode; }
    public BigDecimal getLatitude()   { return latitude; }
    public BigDecimal getLongitude()  { return longitude; }
    public boolean isSupported()      { return supported; }

    // @Setter 를 두지 않는다 (§4). 이 테이블은 ETL 이 만들고 앱은 읽기만 한다.
    // 값을 바꿀 일이 생기면 그때 의도가 드러나는 메서드를 만든다.
}
