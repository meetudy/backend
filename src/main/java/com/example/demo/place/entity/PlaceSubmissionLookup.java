package com.example.demo.place.entity;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 제안당 최신 공공데이터 일치 후보 한 건. 원본과 승인 상태를 변경하지 않는다. */
@Entity
@Table(name = "place_submission_lookup")
public class PlaceSubmissionLookup {
    @Id
    @Column(name = "submission_id")
    private Long submissionId;

    // 제안 PK를 그대로 사용하므로 제안마다 조회 기록이 최대 한 건이다.
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id")
    private PlaceSubmission submission;

    @Enumerated(EnumType.STRING)
    @Column(name = "lookup_status", nullable = false, length = 20)
    private PlaceLookupStatus status;
    // 아래 후보 필드는 공공데이터 응답에서만 채운다. 카카오 값을 대신 저장하는 fallback은 금지한다.
    @Column(name = "public_place_id", length = 50)
    private String publicPlaceId;
    @Column(name = "matched_name", length = 200)
    private String matchedName;
    @Column(name = "matched_road_address", length = 300)
    private String matchedRoadAddress;
    @Column(precision = 10, scale = 7)
    private BigDecimal latitude;
    @Column(precision = 10, scale = 7)
    private BigDecimal longitude;
    @Column(name = "data_reference_month", columnDefinition = "char(6)")
    private String dataReferenceMonth;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected PlaceSubmissionLookup() {}

    public static PlaceSubmissionLookup waiting(PlaceSubmission submission) {
        if (submission == null) throw invalid();
        var lookup = new PlaceSubmissionLookup();
        lookup.submission = submission;
        lookup.status = PlaceLookupStatus.WAITING;
        lookup.createdAt = lookup.updatedAt = LocalDateTime.now();
        return lookup;
    }

    public void start() {
        require(PlaceLookupStatus.WAITING);
        changeStatus(PlaceLookupStatus.PROCESSING);
    }

    /** API 오류는 미일치와 구분한다. 예외 원문·인증키·요청 URL은 저장하지 않는다. */
    public void fail() {
        require(PlaceLookupStatus.PROCESSING);
        changeStatus(PlaceLookupStatus.FAILED);
    }

    /** 검색 재료 부족, 미일치, 복수 후보는 관리자가 확인한다. */
    public void needsReview() {
        require(PlaceLookupStatus.PROCESSING);
        changeStatus(PlaceLookupStatus.NEEDS_REVIEW);
    }

    public void match(String publicId, String name, String address,
                      BigDecimal lat, BigDecimal lon, String referenceMonth) {
        require(PlaceLookupStatus.PROCESSING);
        if (!text(publicId, 50) || !text(name, 200) || !text(address, 300)
                || lat == null || lon == null || lat.scale() > 7 || lon.scale() > 7
                || lat.abs().compareTo(BigDecimal.valueOf(90)) > 0
                || lon.abs().compareTo(BigDecimal.valueOf(180)) > 0
                || referenceMonth == null || !referenceMonth.matches("[0-9]{4}(0[1-9]|1[0-2])")) throw invalid();
        publicPlaceId = publicId;
        matchedName = name;
        matchedRoadAddress = address;
        latitude = lat;
        longitude = lon;
        dataReferenceMonth = referenceMonth;
        changeStatus(PlaceLookupStatus.MATCHED);
    }

    private void require(PlaceLookupStatus expected) {
        if (status != expected) throw invalid();
    }
    private void changeStatus(PlaceLookupStatus next) {
        status = next;
        updatedAt = LocalDateTime.now();
    }
    private static boolean text(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }
    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_PARAMETER);
    }
    public Long getSubmissionId() { return submissionId; }
    public PlaceLookupStatus getStatus() { return status; }
    public String getPublicPlaceId() { return publicPlaceId; }
    public String getMatchedName() { return matchedName; }
    public String getMatchedRoadAddress() { return matchedRoadAddress; }
    public BigDecimal getLatitude() { return latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public String getDataReferenceMonth() { return dataReferenceMonth; }
}
