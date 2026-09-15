package com.example.demo.place.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.OneToOne;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.FetchType;
import jakarta.persistence.CascadeType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 서비스가 직접 관리하는 승인 장소와 현재 시설값.
 *
 * 익명 제안 원본은 {@code place_submission}에 보존하고, 관리자 승인 결과만 이 테이블의
 * 현재값에 반영한다. 시설의 {@code UNKNOWN}은 시설이 없다는 뜻이 아니라 아직 확인하지
 * 못했다는 뜻이다.
 */
@Entity
@Table(name = "curated_place")
public class CuratedPlace {
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;
    public String getDescription() { return description; }
    public void applyApprovedDescription(String value) {
        if (value != null && !value.isBlank()) description = value;
    }
    public void identify(PlaceIdentity identity, String url, BigDecimal lat, BigDecimal lon) {
        this.placeIdentity = identity; this.kakaoPlaceUrl = url; this.latitude = lat; this.longitude = lon;
    }

    /** 검증된 관리자 확인값만 반영하고 제보 원본과 자동 비교 기록은 보존한다. */
    public void correctBasicInformation(String name, String address, BigDecimal lat, BigDecimal lon, String reference) {
        this.name = name;
        this.roadAddress = address;
        this.latitude = lat;
        this.longitude = lon;
        this.basicSourceType = BasicSourceType.DIRECT;
        this.basicSourceReference = reference;
        this.basicCheckedAt = this.updatedAt = LocalDateTime.now();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "road_address", length = 200)
    private String roadAddress;

    @Enumerated(EnumType.STRING)
    @Column(name = "place_type", nullable = false, length = 30)
    private PlaceType placeType;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility_status", nullable = false, length = 20)
    private PlaceVisibilityStatus visibilityStatus;

    /** 필요한 조회에서 함께 읽는다. 장소 삭제가 공유 식별자 삭제로 전파되면 안 된다. */
    @OneToOne(fetch = FetchType.LAZY, optional = false, cascade = CascadeType.PERSIST)
    @JoinColumn(name = "place_identity_id", nullable = false, unique = true)
    private PlaceIdentity placeIdentity;

    @Column(name = "kakao_place_url", length = 200)
    private String kakaoPlaceUrl;

    // DECIMAL(10,7)을 double로 바꾸면 미세한 오차가 생기므로 BigDecimal로 매핑한다.
    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "power_level", nullable = false, length = 20)
    private PowerLevel powerLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "seat_level", nullable = false, length = 20)
    private SeatLevel seatLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "wifi_status", nullable = false, length = 20)
    private AvailabilityStatus wifiStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "reservation_status", nullable = false, length = 20)
    private AvailabilityStatus reservationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "size_level", nullable = false, length = 20)
    private SizeLevel sizeLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "basic_source_type", nullable = false, length = 20)
    private BasicSourceType basicSourceType;

    @Column(name = "basic_source_reference", length = 500)
    private String basicSourceReference;

    /** 장소 기본정보를 마지막으로 확인한 시각. DB 적재 시각인 createdAt과 역할이 다르다. */
    @Column(name = "basic_checked_at", nullable = false)
    private LocalDateTime basicCheckedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** JPA 전용. 애플리케이션에서는 {@link #createReviewRequired}를 사용한다. */
    protected CuratedPlace() {
    }

    /**
     * 기본정보만 확인된 장소를 재검토 대상으로 만든다.
     * 시설은 추정하지 않고 모두 UNKNOWN에서 시작한다.
     */
    public static CuratedPlace createReviewRequired(
            String name,
            String roadAddress,
            BasicSourceType sourceType,
            String sourceReference,
            LocalDateTime checkedAt
    ) {
        LocalDateTime now = LocalDateTime.now();

        CuratedPlace place = new CuratedPlace();
        place.placeIdentity = PlaceIdentity.local();
        place.name = name;
        place.roadAddress = roadAddress;
        place.placeType = PlaceType.CAFE;
        place.visibilityStatus = PlaceVisibilityStatus.REVIEW_REQUIRED;
        place.powerLevel = PowerLevel.UNKNOWN;
        place.seatLevel = SeatLevel.UNKNOWN;
        place.wifiStatus = AvailabilityStatus.UNKNOWN;
        place.reservationStatus = AvailabilityStatus.UNKNOWN;
        place.sizeLevel = SizeLevel.UNKNOWN;
        place.basicSourceType = sourceType;
        place.basicSourceReference = sourceReference;
        place.basicCheckedAt = checkedAt;
        place.createdAt = now;
        place.updatedAt = now;
        return place;
    }

    /** 관리자 검수로 시설값을 확정한 뒤 추천 노출을 허용한다. */
    public void activate() {
        this.visibilityStatus = PlaceVisibilityStatus.ACTIVE;
        this.updatedAt = LocalDateTime.now();
    }

    /** 폐업 확인 또는 운영 판단으로 숨기되 제보와 확정 기록을 위해 행은 보존한다. */
    public void hide() {
        this.visibilityStatus = PlaceVisibilityStatus.HIDDEN;
        this.updatedAt = LocalDateTime.now();
    }

    /** 승인된 시설 현재값을 한 번에 바꿔 서로 다른 검수 시점의 값이 섞이지 않게 한다. */
    public void updateFacilities(
            PowerLevel powerLevel,
            SeatLevel seatLevel,
            AvailabilityStatus wifiStatus,
            AvailabilityStatus reservationStatus,
            SizeLevel sizeLevel
    ) {
        this.powerLevel = powerLevel;
        this.seatLevel = seatLevel;
        this.wifiStatus = wifiStatus;
        this.reservationStatus = reservationStatus;
        this.sizeLevel = sizeLevel;
        this.updatedAt = LocalDateTime.now();
    }

    /**
     * 승인된 부분 제보만 현재값에 병합한다.
     * NULL은 제보자가 답하지 않은 항목이므로 기존 현재값을 덮어쓰지 않는다.
     */
    public void applyApprovedFacilities(
            ReportedPowerLevel powerLevel,
            ReportedSeatLevel seatLevel,
            ReportedAvailabilityStatus wifiStatus,
            ReportedAvailabilityStatus reservationStatus,
            ReportedSizeLevel sizeLevel
    ) {
        if (powerLevel != null) this.powerLevel = PowerLevel.valueOf(powerLevel.name());
        if (seatLevel != null) this.seatLevel = SeatLevel.valueOf(seatLevel.name());
        if (wifiStatus != null) this.wifiStatus = AvailabilityStatus.valueOf(wifiStatus.name());
        if (reservationStatus != null) {
            this.reservationStatus = AvailabilityStatus.valueOf(reservationStatus.name());
        }
        if (sizeLevel != null) this.sizeLevel = SizeLevel.valueOf(sizeLevel.name());
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId()                                { return id; }
    public String getName()                            { return name; }
    public String getRoadAddress()                     { return roadAddress; }
    public PlaceType getPlaceType()                    { return placeType; }
    public PlaceVisibilityStatus getVisibilityStatus() { return visibilityStatus; }
    public PlaceIdentity getPlaceIdentity()            { return placeIdentity; }
    public String getKakaoPlaceId()                    { return placeIdentity.getKakaoPlaceId(); }
    public String getKakaoPlaceUrl()                   { return kakaoPlaceUrl; }
    public BigDecimal getLatitude()                    { return latitude; }
    public BigDecimal getLongitude()                   { return longitude; }
    public PowerLevel getPowerLevel()                  { return powerLevel; }
    public SeatLevel getSeatLevel()                    { return seatLevel; }
    public AvailabilityStatus getWifiStatus()          { return wifiStatus; }
    public AvailabilityStatus getReservationStatus()  { return reservationStatus; }
    public SizeLevel getSizeLevel()                    { return sizeLevel; }
    public BasicSourceType getBasicSourceType()        { return basicSourceType; }
    public String getBasicSourceReference()            { return basicSourceReference; }
    public LocalDateTime getBasicCheckedAt()           { return basicCheckedAt; }
    public LocalDateTime getCreatedAt()                { return createdAt; }
    public LocalDateTime getUpdatedAt()                { return updatedAt; }
}
