package com.example.demo.admin.service;

import com.example.demo.admin.config.AdminAccessPolicy;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.exception.*;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** 제보 원본과 비교 결과를 읽기 전용 DTO로 변환한다. 외부 API 호출이나 승인 상태 변경은 없다. */
@Service
@Transactional(readOnly = true)
public class AdminPlaceSubmissionQueryService {
    private final AdminRepository admins;
    private final PlaceSubmissionRepository submissions;
    private final PlaceSubmissionLookupRepository lookups;
    public AdminPlaceSubmissionQueryService(AdminRepository admins, PlaceSubmissionRepository submissions,
                                           PlaceSubmissionLookupRepository lookups) {
        this.admins = admins; this.submissions = submissions; this.lookups = lookups;
    }

    public ListResult list(String loginId, String status, int page, int size) {
        authorize(loginId, "/api/admin/place-submissions");
        if (page < 0 || size < 1 || size > 100) throw invalid();
        ReviewStatus filter = null;
        if (!"ALL".equals(status)) {
            try { filter = ReviewStatus.valueOf(status); }
            catch (IllegalArgumentException | NullPointerException ex) { throw invalid(); }
        }
        var request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var result = filter == null ? submissions.findAll(request) : submissions.findByStatus(filter, request);
        // 목록마다 비교 결과를 한 번에 읽어 제보 수만큼 쿼리가 늘어나는 N+1을 피한다.
        var comparisons = result.isEmpty() ? Map.<Long, PlaceSubmissionLookup>of()
                : lookups.findAllById(result.getContent().stream().map(PlaceSubmission::getId).toList()).stream()
                .collect(Collectors.toMap(PlaceSubmissionLookup::getSubmissionId, x -> x));
        var items = result.getContent().stream().map(s -> summary(s, comparisons.get(s.getId()))).toList();
        return new ListResult(items, page, size, result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    public Detail detail(String loginId, Long id) {
        authorize(loginId, "/api/admin/place-submissions");
        if (id == null || id <= 0) throw invalid();
        var s = submissions.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
        var lookup = lookups.findById(id).orElse(null);
        var comparison = lookup == null ? null : new Comparison(lookup.getStatus(), lookup.getPublicPlaceId(),
                lookup.getMatchedName(), lookup.getMatchedRoadAddress(), lookup.getLatitude(), lookup.getLongitude(),
                lookup.getDataReferenceMonth());
        MapPoint map = null;
        if (lookup != null && lookup.getStatus() == PlaceLookupStatus.MATCHED
                && lookup.getLatitude() != null && lookup.getLongitude() != null) {
            map = new MapPoint(lookup.getLatitude(), lookup.getLongitude(), "PUBLIC_DATA");
        } else if (s.getResolvedCuratedPlace() != null) {
            var place = s.getResolvedCuratedPlace();
            if (place.getLatitude() != null && place.getLongitude() != null)
                map = new MapPoint(place.getLatitude(), place.getLongitude(), "CURATED");
        }
        CurrentPlace current = null;
        if (s.getResolvedCuratedPlace() != null) {
            var p = s.getResolvedCuratedPlace();
            current = new CurrentPlace(p.getName(),p.getRoadAddress(),p.getLatitude(),p.getLongitude(),
                    p.getBasicSourceType(),p.getBasicSourceReference());
            if (p.getLatitude()!=null && p.getLongitude()!=null)
                map = new MapPoint(p.getLatitude(),p.getLongitude(),"CURATED");
        }
        return new Detail(summary(s, lookup), new Facilities(s.getPowerLevel(), s.getSeatLevel(), s.getWifiStatus(),
                s.getReservationStatus(), s.getSizeLevel()), s.getNote(), s.getSourceType(), s.getEvidenceReference(),
                offset(s.getObservedAt()), comparison, map, offset(s.getReviewedAt()), s.getRejectionReason(),
                s.getStatus() == ReviewStatus.PENDING, s.getSubmittedDescription(), current);
    }

    private void authorize(String loginId, String path) {
        if (loginId == null) throw new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED);
        var admin = admins.findByLoginId(loginId).orElseThrow(() -> new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED));
        if (!admin.isActive() || !AdminAccessPolicy.allows(admin.getRole(), "GET", path))
            throw new BusinessException(ErrorCode.ADMIN_FORBIDDEN);
    }
    private static Summary summary(PlaceSubmission s, PlaceSubmissionLookup lookup) {
        boolean matched = lookup != null && lookup.getStatus() == PlaceLookupStatus.MATCHED;
        String name = s.getSubmittedName();
        String address = s.getSubmittedRoadAddress();
        if ((name == null || name.isBlank()) && matched) name = lookup.getMatchedName();
        if ((address == null || address.isBlank()) && matched) address = lookup.getMatchedRoadAddress();
        return new Summary(s.getId(), name, address, s.getSubmittedKakaoPlaceId(), s.getSubmittedKakaoPlaceUrl(),
                s.getStatus(), s.getSubmitterType(), offset(s.getCreatedAt()));
    }
    private static OffsetDateTime offset(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime();
    }
    private static BusinessException invalid() { return new BusinessException(ErrorCode.INVALID_PARAMETER); }
    public record ListResult(List<Summary> items, int page, int size, long totalElements, int totalPages, boolean hasNext) {}
    public record Summary(Long id, String name, String roadAddress, String kakaoPlaceId, String kakaoPlaceUrl,
                          ReviewStatus status, SubmitterType submitterType, OffsetDateTime createdAt) {}
    public record Facilities(ReportedPowerLevel powerLevel, ReportedSeatLevel seatLevel,
                             ReportedAvailabilityStatus wifiStatus, ReportedAvailabilityStatus reservationStatus,
                             ReportedSizeLevel sizeLevel) {}
    public record Comparison(PlaceLookupStatus status, String publicPlaceId, String name, String roadAddress,
                             BigDecimal latitude, BigDecimal longitude, String dataReferenceMonth) {}
    public record MapPoint(BigDecimal latitude, BigDecimal longitude, String source) {}
    public record CurrentPlace(String name, String roadAddress, BigDecimal latitude, BigDecimal longitude,
                               BasicSourceType sourceType, String sourceReference) {}
    public record Detail(Summary submission, Facilities facilities, String note, EvidenceSourceType sourceType,
                         String evidenceReference, OffsetDateTime observedAt, Comparison comparison, MapPoint map,
                         OffsetDateTime reviewedAt, String rejectionReason, boolean reviewable, String description,
                         CurrentPlace currentPlace) {}
}
