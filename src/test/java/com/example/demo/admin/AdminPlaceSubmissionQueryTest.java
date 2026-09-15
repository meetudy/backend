package com.example.demo.admin;

import com.example.demo.admin.entity.*;
import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.admin.service.AdminPlaceSubmissionQueryService;
import com.example.demo.common.exception.*;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.*;
import java.math.BigDecimal;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

/** DB 없이 상태 필터·일괄 비교 조회·지도 출처·민감정보 차단의 응답 계약을 확인한다. */
class AdminPlaceSubmissionQueryTest {
    final AdminRepository admins = mock(AdminRepository.class);
    final PlaceSubmissionRepository submissions = mock(PlaceSubmissionRepository.class);
    final PlaceSubmissionLookupRepository lookups = mock(PlaceSubmissionLookupRepository.class);
    final AdminPlaceSubmissionQueryService service = new AdminPlaceSubmissionQueryService(admins, submissions, lookups);
    void login() { when(admins.findByLoginId("reviewer")).thenReturn(Optional.of(Admin.create("reviewer", "not-a-real-hash", "검수자"))); }
    PlaceSubmission submission() {
        var s = mock(PlaceSubmission.class);
        when(s.getId()).thenReturn(7L);
        when(s.getStatus()).thenReturn(ReviewStatus.PENDING);
        when(s.getSubmitterType()).thenReturn(SubmitterType.ANONYMOUS);
        return s;
    }
    @Test void filtersStatusesAndUsesStableOrderWithOneComparisonBatch() {
        login();
        var s = submission();
        var request = PageRequest.of(0,20,Sort.by(Sort.Direction.DESC,"createdAt","id"));
        when(submissions.findByStatus(ReviewStatus.PENDING,request)).thenReturn(new PageImpl<>(List.of(s),request,21));
        var result = service.list("reviewer","PENDING",0,20);
        assertThat(result.items()).hasSize(1);
        assertThat(result.totalElements()).isEqualTo(21);
        assertThat(result.hasNext()).isTrue();
        verify(lookups).findAllById(List.of(7L));
        verify(lookups,never()).findById(any());
        for (var status : List.of(ReviewStatus.APPROVED, ReviewStatus.REJECTED)) {
            when(submissions.findByStatus(status,request)).thenReturn(Page.empty(request));
            assertThat(service.list("reviewer",status.name(),0,20).items()).isEmpty();
        }
        when(submissions.findAll(request)).thenReturn(Page.empty(request));
        assertThat(service.list("reviewer","ALL",0,20).items()).isEmpty();
    }
    @Test void detailIncludesFacilitiesAndMatchedCoordinatesWithoutInventedProfile() {
        login();
        var s = submission();
        when(submissions.findById(7L)).thenReturn(Optional.of(s));
        var lookup = mock(PlaceSubmissionLookup.class);
        when(lookup.getStatus()).thenReturn(PlaceLookupStatus.MATCHED);
        when(lookup.getMatchedName()).thenReturn("비교된 카페");
        when(lookup.getLatitude()).thenReturn(new BigDecimal("37.5"));
        when(lookup.getLongitude()).thenReturn(new BigDecimal("127.0"));
        when(lookups.findById(7L)).thenReturn(Optional.of(lookup));
        var detail = service.detail("reviewer",7L);
        assertThat(detail.submission().name()).isEqualTo("비교된 카페");
        assertThat(detail.submission().submitterType()).isEqualTo(SubmitterType.ANONYMOUS);
        assertThat(detail.map().source()).isEqualTo("PUBLIC_DATA");
        assertThat(detail.reviewable()).isTrue();
        assertThat(detail.facilities()).isNotNull();
        verify(s,never()).getReviewedByAdmin();
    }
    @Test void missingComparisonDoesNotInventCoordinatesAndProcessedItemIsReadOnly() {
        login();
        var s = submission();
        when(s.getStatus()).thenReturn(ReviewStatus.REJECTED);
        when(s.getRejectionReason()).thenReturn("근거 확인 불가");
        when(submissions.findById(7L)).thenReturn(Optional.of(s));
        var detail = service.detail("reviewer",7L);
        assertThat(detail.map()).isNull();
        assertThat(detail.comparison()).isNull();
        assertThat(detail.reviewable()).isFalse();
        assertThat(detail.rejectionReason()).isEqualTo("근거 확인 불가");
        var place = mock(CuratedPlace.class);
        when(place.getLatitude()).thenReturn(new BigDecimal("37.6"));
        when(place.getLongitude()).thenReturn(new BigDecimal("127.1"));
        when(s.getResolvedCuratedPlace()).thenReturn(place);
        assertThat(service.detail("reviewer",7L).map().source()).isEqualTo("CURATED");
    }
    @Test void approvedCorrectionIsVisibleAlongsideOriginalComparison() {
        login();
        var s=submission();
        when(submissions.findById(7L)).thenReturn(Optional.of(s));
        var p=CuratedPlace.createReviewRequired("수정 카페","수정 주소",BasicSourceType.DIRECT,"공식 안내 확인",java.time.LocalDateTime.now());
        p.correctBasicInformation("수정 카페","수정 주소",new BigDecimal("37.6"),new BigDecimal("127.1"),"공식 안내 확인");
        when(s.getResolvedCuratedPlace()).thenReturn(p);
        var lookup=mock(PlaceSubmissionLookup.class);
        when(lookup.getStatus()).thenReturn(PlaceLookupStatus.MATCHED);
        when(lookup.getLatitude()).thenReturn(new BigDecimal("37.5"));
        when(lookup.getLongitude()).thenReturn(new BigDecimal("127.0"));
        when(lookups.findById(7L)).thenReturn(Optional.of(lookup));
        var result=service.detail("reviewer",7L);
        assertThat(result.currentPlace().name()).isEqualTo("수정 카페");
        assertThat(result.currentPlace().sourceReference()).isEqualTo("공식 안내 확인");
        assertThat(result.map().latitude()).isEqualByComparingTo("37.6");
        assertThat(result.comparison().latitude()).isEqualByComparingTo("37.5");
    }
    @Test void rejectsUnauthenticatedDisabledAndInvalidRequests() {
        assertThatThrownBy(() -> service.list(null,"ALL",0,20)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(submissions,lookups);
        login();
        for (String status : new String[]{"BAD","pending",null})
            assertThatThrownBy(() -> service.list("reviewer",status,0,20)).isInstanceOf(BusinessException.class);
        for (int size : new int[]{0,101})
            assertThatThrownBy(() -> service.list("reviewer","ALL",0,size)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.list("reviewer","ALL",-1,20)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.detail("reviewer",0L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.detail("reviewer",99L)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
        var admin = Admin.create("reviewer","unused","검수자"); admin.disable();
        when(admins.findByLoginId("reviewer")).thenReturn(Optional.of(admin));
        assertThatThrownBy(() -> service.detail("reviewer",7L)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ADMIN_FORBIDDEN));
    }
}
