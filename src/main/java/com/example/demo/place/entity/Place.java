package com.example.demo.place.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 역 주변 장소 <b>캐시</b>. 원본은 Kakao Local API 다.
 *
 * <h3>마스터가 아니라 캐시다 — 설계 전반이 여기서 갈린다</h3>
 * <ul>
 *   <li>같은 카페가 강남·역삼 양쪽에서 잡히면 <b>2행</b>이 된다. 이름·좌표가 중복 저장된다.
 *       논리적으로 {@code PLACE}—{@code STATION} 은 M:N 인데, 교차 테이블을 두지 않고
 *       행을 복제해 N:1 로 풀었다. 캐시라 갱신 이상이 없고, 조회가 항상 역 기준이라
 *       조인을 없애는 쪽이 이득이다 (docs/erd.md §7).</li>
 *   <li>{@code room} 은 확정 시 이 엔티티를 FK 로 참조하지 않고 <b>값을 복사</b>한다.
 *       TTL 로 지워질 수 있기 때문이다.</li>
 * </ul>
 *
 * <h3>시설 정보는 {@code Boolean} 이다 — {@code boolean} 이 아니다</h3>
 * <b>{@code null} 은 "모름"이지 "없음"이 아니다.</b> Kakao 는 콘센트·와이파이·좌석을
 * 주지 않으므로 대부분의 행이 {@code null} 로 시작한다.
 * 원시 타입으로 두면 {@code false} 가 되어 <b>"콘센트 없음"이라고 단언하는 셈</b>이고,
 * 필터를 걸었을 때 멀쩡한 카페가 전부 사라진다.
 */
@Entity
@Table(name = "place")
public class Place {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 캐시 키. {@code station_collection.station_name} 을 FK 로 참조한다.
     * <b>"역" 테이블을 참조하는 게 아니다</b> — 그런 테이블이 없다.
     */
    @Column(name = "station_name", nullable = false, length = 50)
    private String stationName;

    /** Kakao 가 준 값 그대로. 숫자처럼 보이지만 문자열로 다룬다. */
    @Column(name = "kakao_id", nullable = false, length = 32)
    private String kakaoId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "category_name", length = 100)
    private String categoryName;

    /** CE7(카페) / FD6(음식점) 등. {@code PlaceClassifier} 의 1차 분류 기준. */
    @Column(name = "category_group_code", length = 10)
    private String categoryGroupCode;

    @Column(name = "tier")
    private Byte tier;

    // DECIMAL(10,7) → BigDecimal. double 로 받으면 좌표에 미세한 오차가 섞인다.
    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "road_address", length = 200)
    private String roadAddress;

    @Column(name = "place_url", length = 200)
    private String placeUrl;

    @Column(name = "phone", length = 30)
    private String phone;

    // ⚠ Boolean (래퍼)이다. null = 모름.
    @Column(name = "has_wifi")
    private Boolean hasWifi;

    @Column(name = "has_power")
    private Boolean hasPower;

    @Column(name = "reservable")
    private Boolean reservable;

    @Enumerated(EnumType.STRING)
    @Column(name = "feature_source", length = 20)
    private FeatureSource featureSource;

    @Column(name = "feature_updated_at")
    private LocalDateTime featureUpdatedAt;

    /** 캐시 TTL 판정용. */
    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt;

    protected Place() {
    }

    /**
     * Kakao 응답 한 건을 캐시 행으로 만든다.
     *
     * 필드가 많아 생성자 대신 빌더를 쓴다. 파라미터 10개를 순서대로 받으면
     * {@code roadAddress} 와 {@code placeUrl} 을 바꿔 넣어도 컴파일이 통과한다.
     */
    public static Builder builder(String stationName, String kakaoId, String name) {
        return new Builder(stationName, kakaoId, name);
    }

    /**
     * 시설 정보를 채운다. <b>출처를 함께 남긴다</b> —
     * 추정한 값과 사람이 확인한 값을 구분하지 못하면 무엇을 다시 확인해야 할지 알 수 없다.
     */
    public void updateFeatures(Boolean hasWifi, Boolean hasPower, Boolean reservable,
                               FeatureSource source) {
        this.hasWifi = hasWifi;
        this.hasPower = hasPower;
        this.reservable = reservable;
        this.featureSource = source;
        this.featureUpdatedAt = LocalDateTime.now();
    }

    /** {@code PlaceClassifier} 가 매긴 분류를 반영한다. */
    public void classifyAs(byte tier) {
        this.tier = tier;
    }

    public Long getId()                        { return id; }
    public String getStationName()             { return stationName; }
    public String getKakaoId()                 { return kakaoId; }
    public String getName()                    { return name; }
    public String getCategoryName()            { return categoryName; }
    public String getCategoryGroupCode()       { return categoryGroupCode; }
    public Byte getTier()                      { return tier; }
    public BigDecimal getLatitude()            { return latitude; }
    public BigDecimal getLongitude()           { return longitude; }
    public String getRoadAddress()             { return roadAddress; }
    public String getPlaceUrl()                { return placeUrl; }
    public String getPhone()                   { return phone; }
    public Boolean getHasWifi()                { return hasWifi; }
    public Boolean getHasPower()               { return hasPower; }
    public Boolean getReservable()             { return reservable; }
    public FeatureSource getFeatureSource()    { return featureSource; }
    public LocalDateTime getFeatureUpdatedAt() { return featureUpdatedAt; }
    public LocalDateTime getFetchedAt()        { return fetchedAt; }

    /** @see Place#builder(String, String, String) */
    public static final class Builder {

        private final Place p = new Place();

        private Builder(String stationName, String kakaoId, String name) {
            p.stationName = stationName;
            p.kakaoId = kakaoId;
            p.name = name;
            p.fetchedAt = LocalDateTime.now();
        }

        public Builder category(String categoryName, String categoryGroupCode) {
            p.categoryName = categoryName;
            p.categoryGroupCode = categoryGroupCode;
            return this;
        }

        public Builder coordinate(BigDecimal latitude, BigDecimal longitude) {
            p.latitude = latitude;
            p.longitude = longitude;
            return this;
        }

        public Builder address(String roadAddress) {
            p.roadAddress = roadAddress;
            return this;
        }

        public Builder contact(String placeUrl, String phone) {
            p.placeUrl = placeUrl;
            p.phone = phone;
            return this;
        }

        public Builder tier(byte tier) {
            p.tier = tier;
            return this;
        }

        public Place build() {
            return p;
        }
    }
}
