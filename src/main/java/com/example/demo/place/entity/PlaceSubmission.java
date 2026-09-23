package com.example.demo.place.entity;

import com.example.demo.admin.entity.Admin;
import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * DB에 없는 새 카페와 부분 시설값을 보존하는 승인 전 원본.
 *
 * 익명 사용자는 계정 FK 없이 {@link SubmitterType#ANONYMOUS} 값으로만 기록한다.
 * 승인 시 새 {@link CuratedPlace}를 만들거나 기존 장소와 병합하지만, 제출 당시의 값은
 * 수정하지 않아 관리자 판단과 중복 제안 이력을 다시 확인할 수 있게 한다.
 */
@Entity
@Table(name = "place_submission")
public class PlaceSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 알림 전용 조건부 SQL만 갱신한다. 심사 엔티티의 오래된 값으로 완료 기록을 덮지 않는다.
    @Column(name = "notification_job_id", insertable = false, updatable = false)
    private Long notificationJobId;

    @Column(name = "submitted_name", length = 100)
    private String submittedName;

    @Column(name = "submitted_road_address", length = 200)
    private String submittedRoadAddress;

    @Column(name = "submitted_kakao_place_id", length = 32)
    private String submittedKakaoPlaceId;

    @Column(name = "submitted_kakao_place_url", length = 200)
    private String submittedKakaoPlaceUrl;

    @Column(name = "submitted_latitude", precision = 10, scale = 7)
    private BigDecimal submittedLatitude;

    @Column(name = "submitted_longitude", precision = 10, scale = 7)
    private BigDecimal submittedLongitude;

    // 제출자가 답하지 않은 시설은 NULL이다. 현재값의 UNKNOWN과 의미가 다르다.
    @Enumerated(EnumType.STRING)
    @Column(name = "power_level", length = 20)
    private ReportedPowerLevel powerLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "seat_level", length = 20)
    private ReportedSeatLevel seatLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "wifi_status", length = 20)
    private ReportedAvailabilityStatus wifiStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "reservation_status", length = 20)
    private ReportedAvailabilityStatus reservationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "size_level", length = 20)
    private ReportedSizeLevel sizeLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "submitter_type", nullable = false, length = 20)
    private SubmitterType submitterType;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 20)
    private EvidenceSourceType sourceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "submission_status", nullable = false, length = 20)
    private ReviewStatus status;

    /** 원출처가 실제 관찰일을 명확하게 제공할 때만 채운다. */
    @Column(name = "observed_at")
    private LocalDateTime observedAt;

    @Column(name = "evidence_reference", length = 500)
    private String evidenceReference;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "submitted_description", columnDefinition = "TEXT")
    private String submittedDescription;

    public String getSubmittedDescription() { return submittedDescription; }
    public void describe(String description) {
        if (description != null && description.codePointCount(0, description.length()) > 2000)
            throw invalid("설명은 2000자 이하여야 한다");
        this.submittedDescription = description == null || description.isBlank() ? null : description.strip();
    }

    /** 승인 결과. 새 장소를 만들거나 기존 중복 장소와 병합한 경우 모두 채운다. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_curated_place_id")
    private CuratedPlace resolvedCuratedPlace;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by_admin_id")
    private Admin reviewedByAdmin;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    /** 알림 활성화와 동일한 DB 한국 시각을 새 접수의 기준으로 사용한다. */
    public void recordReceiptTime(LocalDateTime time) {
        if (id != null || time == null || time.getNano() % 1000 != 0) throw invalid("접수 시각이 올바르지 않다");
        createdAt = time;
    }

    /** JPA 전용. 애플리케이션에서는 제출 경로에 맞는 builder를 사용한다. */
    protected PlaceSubmission() {
    }

    /** 공개 API에서 들어온 계정 없는 장소 제안. */
    public static Builder anonymous(String name, String roadAddress) {
        return new Builder(name, roadAddress, SubmitterType.ANONYMOUS);
    }

    /** 검색 결과의 이름·주소·좌표를 저장하지 않고, 허용된 ID·링크만 접수한다. */
    public static Builder anonymousKakao(String placeId, String placeUrl) {
        if (placeId == null || !placeId.matches("[1-9][0-9]{0,31}")
                || !( ("https://place.map.kakao.com/" + placeId).equals(placeUrl)
                    || ("http://place.map.kakao.com/" + placeId).equals(placeUrl))) {
            throw invalid("카카오 장소 ID와 해당 장소의 상세 링크가 필요하다");
        }
        Builder builder = new Builder(null, null, SubmitterType.ANONYMOUS);
        builder.kakaoOnly = true;
        return builder.kakao(placeId, "https://place.map.kakao.com/" + placeId);
    }

    /** 프로젝트 구성원이 직접 확인한 장소 제안. */
    public static Builder gdg(String name, String roadAddress) {
        return new Builder(name, roadAddress, SubmitterType.GDG);
    }

    /** 관리자가 검수 화면에서 직접 등록한 장소 제안. */
    public static Builder submittedByAdmin(String name, String roadAddress) {
        return new Builder(name, roadAddress, SubmitterType.ADMIN);
    }

    /** GitHub 등 허용된 외부 자료에서 자동 적재한 장소 제안. */
    public static Builder system(
            String name,
            String roadAddress,
            EvidenceSourceType sourceType,
            String evidenceReference
    ) {
        return new Builder(name, roadAddress, SubmitterType.SYSTEM)
                .source(sourceType, evidenceReference);
    }

    /**
     * 관리자 승인 결과를 기록한다.
     * 장소 생성·부분 시설값 반영·이 상태 변경은 서비스의 한 트랜잭션 안에서 실행해야 한다.
     */
    public void approve(Admin reviewer, CuratedPlace resolvedPlace) {
        ensurePending();
        if (reviewer == null || resolvedPlace == null) {
            throw invalid("승인에는 관리자와 해결된 자체 장소가 필요하다");
        }

        this.status = ReviewStatus.APPROVED;
        this.resolvedCuratedPlace = resolvedPlace;
        this.reviewedByAdmin = reviewer;
        this.reviewedAt = LocalDateTime.now();
        this.rejectionReason = null;
    }

    /** 반려된 원본도 삭제하지 않고 판단 이유와 함께 보존한다. */
    public void reject(Admin reviewer, String reason) {
        ensurePending();
        if (reviewer == null || isBlank(reason)) {
            throw invalid("반려에는 관리자와 반려 사유가 필요하다");
        }

        this.status = ReviewStatus.REJECTED;
        this.resolvedCuratedPlace = null;
        this.reviewedByAdmin = reviewer;
        this.reviewedAt = LocalDateTime.now();
        this.rejectionReason = reason;
    }

    private void ensurePending() {
        if (status != ReviewStatus.PENDING) {
            throw new BusinessException(ErrorCode.PLACE_SUBMISSION_ALREADY_REVIEWED);
        }
    }

    private static BusinessException invalid(String detail) {
        return new BusinessException(ErrorCode.INVALID_PLACE_SUBMISSION, detail);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public Long getId()                                      { return id; }
    public String getSubmittedName()                          { return submittedName; }
    public String getSubmittedRoadAddress()                   { return submittedRoadAddress; }
    public String getSubmittedKakaoPlaceId()                  { return submittedKakaoPlaceId; }
    public String getSubmittedKakaoPlaceUrl()                 { return submittedKakaoPlaceUrl; }
    public BigDecimal getSubmittedLatitude()                  { return submittedLatitude; }
    public BigDecimal getSubmittedLongitude()                 { return submittedLongitude; }
    public ReportedPowerLevel getPowerLevel()                 { return powerLevel; }
    public ReportedSeatLevel getSeatLevel()                   { return seatLevel; }
    public ReportedAvailabilityStatus getWifiStatus()         { return wifiStatus; }
    public ReportedAvailabilityStatus getReservationStatus()  { return reservationStatus; }
    public ReportedSizeLevel getSizeLevel()                   { return sizeLevel; }
    public SubmitterType getSubmitterType()                   { return submitterType; }
    public EvidenceSourceType getSourceType()                 { return sourceType; }
    public ReviewStatus getStatus()                           { return status; }
    public LocalDateTime getObservedAt()                      { return observedAt; }
    public String getEvidenceReference()                      { return evidenceReference; }
    public String getNote()                                   { return note; }
    public CuratedPlace getResolvedCuratedPlace()             { return resolvedCuratedPlace; }
    public Admin getReviewedByAdmin()                         { return reviewedByAdmin; }
    public LocalDateTime getReviewedAt()                      { return reviewedAt; }
    public String getRejectionReason()                        { return rejectionReason; }
    public LocalDateTime getCreatedAt()                       { return createdAt; }

    /** 필드가 많은 제출 스냅샷에서 위치가 뒤바뀌는 긴 생성자를 피하기 위한 빌더. */
    public static final class Builder {

        private final PlaceSubmission submission = new PlaceSubmission();
        private boolean kakaoOnly;

        private Builder(String name, String roadAddress, SubmitterType submitterType) {
            submission.submittedName = name;
            submission.submittedRoadAddress = roadAddress;
            submission.submitterType = submitterType;
            submission.status = ReviewStatus.PENDING;
            submission.createdAt = LocalDateTime.now();
        }

        public Builder kakao(String placeId, String placeUrl) {
            submission.submittedKakaoPlaceId = placeId;
            submission.submittedKakaoPlaceUrl = placeUrl;
            return this;
        }

        public Builder coordinates(BigDecimal latitude, BigDecimal longitude) {
            submission.submittedLatitude = latitude;
            submission.submittedLongitude = longitude;
            return this;
        }

        public Builder facilities(
                ReportedPowerLevel powerLevel,
                ReportedSeatLevel seatLevel,
                ReportedAvailabilityStatus wifiStatus,
                ReportedAvailabilityStatus reservationStatus,
                ReportedSizeLevel sizeLevel
        ) {
            submission.powerLevel = powerLevel;
            submission.seatLevel = seatLevel;
            submission.wifiStatus = wifiStatus;
            submission.reservationStatus = reservationStatus;
            submission.sizeLevel = sizeLevel;
            return this;
        }

        public Builder source(EvidenceSourceType sourceType, String evidenceReference) {
            submission.sourceType = sourceType;
            submission.evidenceReference = evidenceReference;
            return this;
        }

        public Builder evidenceReference(String evidenceReference) {
            submission.evidenceReference = evidenceReference;
            return this;
        }

        public Builder observedAt(LocalDateTime observedAt) {
            submission.observedAt = observedAt;
            return this;
        }

        public Builder note(String note) {
            submission.note = note;
            return this;
        }

        public PlaceSubmission build() {
            validateRequiredText();
            validateFacilities();
            validateCoordinates();
            validateSource();
            return submission;
        }

        private void validateRequiredText() {
            if (kakaoOnly) return;
            if (isBlank(submission.submittedName) || isBlank(submission.submittedRoadAddress)) {
                throw invalid("상호와 도로명주소는 필수다");
            }
        }

        private void validateFacilities() {
            if (submission.powerLevel == null
                    && submission.seatLevel == null
                    && submission.wifiStatus == null
                    && submission.reservationStatus == null
                    && submission.sizeLevel == null) {
                throw invalid("시설값을 하나 이상 입력해야 한다");
            }
        }

        private void validateCoordinates() {
            if ((submission.submittedLatitude == null) != (submission.submittedLongitude == null)) {
                throw invalid("위도와 경도는 함께 입력해야 한다");
            }
        }

        private void validateSource() {
            if (submission.sourceType != null && isBlank(submission.evidenceReference)) {
                throw invalid("외부 출처가 있으면 근거 참조가 필요하다");
            }
            if (submission.submitterType == SubmitterType.SYSTEM
                    && (submission.sourceType == null || isBlank(submission.evidenceReference))) {
                throw invalid("자동 적재에는 외부 출처와 근거 참조가 필요하다");
            }
        }
    }
}
