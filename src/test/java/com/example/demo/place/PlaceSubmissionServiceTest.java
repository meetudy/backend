package com.example.demo.place;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.service.PlaceSubmissionService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 접수 정책을 DB 없이 검증한다. 특히 기본정보 비저장과 대기 중복 허용을 확인한다. */
class PlaceSubmissionServiceTest {
    final PlaceSubmissionRepository submissions = mock(PlaceSubmissionRepository.class);
    final CuratedPlaceRepository places = mock(CuratedPlaceRepository.class);
    final PlaceSubmissionService service = new PlaceSubmissionService(submissions, places);

    PlaceSubmissionService.Request request(String link, ReportedAvailabilityStatus wifi) {
        return new PlaceSubmissionService.Request("123", link, null, null, wifi, null, null);
    }

    @Test void storesOnlyReferenceAndFacilitiesAndAllowsRepeatedPending() {
        var request = request("http://place.map.kakao.com/123", ReportedAvailabilityStatus.UNAVAILABLE);
        service.submit(request);
        service.submit(request);
        var captured = ArgumentCaptor.forClass(PlaceSubmission.class);
        verify(submissions, times(2)).saveAndFlush(captured.capture());
        var stored = captured.getValue();
        assertNull(stored.getSubmittedName());
        assertNull(stored.getSubmittedRoadAddress());
        assertNull(stored.getSubmittedLatitude());
        assertNull(stored.getSubmittedLongitude());
        assertEquals("https://place.map.kakao.com/123", stored.getSubmittedKakaoPlaceUrl());
        assertEquals(SubmitterType.ANONYMOUS, stored.getSubmitterType());
        assertEquals(ReviewStatus.PENDING, stored.getStatus());
        assertEquals(ReportedAvailabilityStatus.UNAVAILABLE, stored.getWifiStatus());
    }

    @Test void rejectsMissingFacilitiesAndMismatchedOrExternalLinks() {
        assertThrows(BusinessException.class, () -> service.submit(request("https://place.map.kakao.com/123", null)));
        assertThrows(BusinessException.class, () -> service.submit(request("https://place.map.kakao.com/456", ReportedAvailabilityStatus.AVAILABLE)));
        assertThrows(BusinessException.class, () -> service.submit(request("https://example.com/123", ReportedAvailabilityStatus.AVAILABLE)));
        verifyNoInteractions(submissions);
    }

    @Test void rejectsRegisteredPlace() {
        when(places.existsByKakaoPlaceId("123")).thenReturn(true);
        assertThrows(BusinessException.class, () -> service.submit(request("https://place.map.kakao.com/123", ReportedAvailabilityStatus.AVAILABLE)));
        verifyNoInteractions(submissions);
    }
}
