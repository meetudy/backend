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

import java.time.LocalDateTime;

/**
 * 승인된 자체 장소에 대한 부분 시설 수정 제보 원본.
 *
 * NULL인 시설값은 "없음"이 아니라 이 제보가 해당 항목에 답하지 않았다는 뜻이다.
 * 승인 시 NULL이 아닌 값만 {@link CuratedPlace} 현재값에 병합하고 원본 행은 그대로 보존한다.
 */
@Entity
@Table(name = "facility_report")
public class FacilityReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "curated_place_id", nullable = false)
    private CuratedPlace curatedPlace;

    @Enumerated(EnumType.STRING)
    @Column(name = "submitter_type", nullable = false, length = 20)
    private SubmitterType submitterType;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 20)
    private EvidenceSourceType sourceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "report_status", nullable = false, length = 20)
    private ReviewStatus status;

    @Column(name = "observed_at")
    private LocalDateTime observedAt;

    @Column(name = "evidence_reference", length = 500)
    private String evidenceReference;

    @Column(name = "note", length = 500)
    private String note;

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by_admin_id")
    private Admin reviewedByAdmin;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** JPA 전용. 애플리케이션에서는 제출 경로에 맞는 builder를 사용한다. */
    protected FacilityReport() {
    }

    public static Builder anonymous(CuratedPlace place) {
        return new Builder(place, SubmitterType.ANONYMOUS);
    }

    public static Builder gdg(CuratedPlace place) {
        return new Builder(place, SubmitterType.GDG);
    }

    public static Builder submittedByAdmin(CuratedPlace place) {
        return new Builder(place, SubmitterType.ADMIN);
    }

    public static Builder system(
            CuratedPlace place,
            EvidenceSourceType sourceType,
            String evidenceReference
    ) {
        return new Builder(place, SubmitterType.SYSTEM).source(sourceType, evidenceReference);
    }

    /** NULL이 아닌 제보값 병합과 검수 상태 변경을 한 도메인 연산으로 처리한다. */
    public void approve(Admin reviewer) {
        ensurePending();
        if (reviewer == null) {
            throw invalid("승인에는 관리자가 필요하다");
        }

        curatedPlace.applyApprovedFacilities(
                powerLevel,
                seatLevel,
                wifiStatus,
                reservationStatus,
                sizeLevel
        );
        this.status = ReviewStatus.APPROVED;
        this.reviewedByAdmin = reviewer;
        this.reviewedAt = LocalDateTime.now();
        this.rejectionReason = null;
    }

    /** 반려 시 자체 장소 현재값은 바꾸지 않는다. */
    public void reject(Admin reviewer, String reason) {
        ensurePending();
        if (reviewer == null || isBlank(reason)) {
            throw invalid("반려에는 관리자와 반려 사유가 필요하다");
        }

        this.status = ReviewStatus.REJECTED;
        this.reviewedByAdmin = reviewer;
        this.reviewedAt = LocalDateTime.now();
        this.rejectionReason = reason;
    }

    private void ensurePending() {
        if (status != ReviewStatus.PENDING) {
            throw new BusinessException(ErrorCode.FACILITY_REPORT_ALREADY_REVIEWED);
        }
    }

    private static BusinessException invalid(String detail) {
        return new BusinessException(ErrorCode.INVALID_FACILITY_REPORT, detail);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public Long getId()                                      { return id; }
    public CuratedPlace getCuratedPlace()                    { return curatedPlace; }
    public SubmitterType getSubmitterType()                  { return submitterType; }
    public EvidenceSourceType getSourceType()                { return sourceType; }
    public ReviewStatus getStatus()                          { return status; }
    public LocalDateTime getObservedAt()                     { return observedAt; }
    public String getEvidenceReference()                     { return evidenceReference; }
    public String getNote()                                  { return note; }
    public ReportedPowerLevel getPowerLevel()                { return powerLevel; }
    public ReportedSeatLevel getSeatLevel()                  { return seatLevel; }
    public ReportedAvailabilityStatus getWifiStatus()        { return wifiStatus; }
    public ReportedAvailabilityStatus getReservationStatus() { return reservationStatus; }
    public ReportedSizeLevel getSizeLevel()                  { return sizeLevel; }
    public Admin getReviewedByAdmin()                        { return reviewedByAdmin; }
    public LocalDateTime getReviewedAt()                     { return reviewedAt; }
    public String getRejectionReason()                       { return rejectionReason; }
    public LocalDateTime getCreatedAt()                      { return createdAt; }

    /** 부분 시설값과 근거 필드가 많은 제보에서 긴 생성자를 피하기 위한 빌더. */
    public static final class Builder {

        private final FacilityReport report = new FacilityReport();

        private Builder(CuratedPlace place, SubmitterType submitterType) {
            report.curatedPlace = place;
            report.submitterType = submitterType;
            report.status = ReviewStatus.PENDING;
            report.createdAt = LocalDateTime.now();
        }

        public Builder facilities(
                ReportedPowerLevel powerLevel,
                ReportedSeatLevel seatLevel,
                ReportedAvailabilityStatus wifiStatus,
                ReportedAvailabilityStatus reservationStatus,
                ReportedSizeLevel sizeLevel
        ) {
            report.powerLevel = powerLevel;
            report.seatLevel = seatLevel;
            report.wifiStatus = wifiStatus;
            report.reservationStatus = reservationStatus;
            report.sizeLevel = sizeLevel;
            return this;
        }

        public Builder source(EvidenceSourceType sourceType, String evidenceReference) {
            report.sourceType = sourceType;
            report.evidenceReference = evidenceReference;
            return this;
        }

        public Builder evidenceReference(String evidenceReference) {
            report.evidenceReference = evidenceReference;
            return this;
        }

        public Builder observedAt(LocalDateTime observedAt) {
            report.observedAt = observedAt;
            return this;
        }

        public Builder note(String note) {
            report.note = note;
            return this;
        }

        public FacilityReport build() {
            validatePlace();
            validateFacilities();
            validateSource();
            return report;
        }

        private void validatePlace() {
            if (report.curatedPlace == null) {
                throw invalid("시설을 수정할 자체 장소가 필요하다");
            }
        }

        private void validateFacilities() {
            if (report.powerLevel == null
                    && report.seatLevel == null
                    && report.wifiStatus == null
                    && report.reservationStatus == null
                    && report.sizeLevel == null) {
                throw invalid("시설값을 하나 이상 입력해야 한다");
            }
        }

        private void validateSource() {
            if (report.sourceType != null && isBlank(report.evidenceReference)) {
                throw invalid("외부 출처가 있으면 근거 참조가 필요하다");
            }
            if (report.submitterType == SubmitterType.SYSTEM
                    && (report.sourceType == null || isBlank(report.evidenceReference))) {
                throw invalid("자동 적재에는 외부 출처와 근거 참조가 필요하다");
            }
        }
    }
}
