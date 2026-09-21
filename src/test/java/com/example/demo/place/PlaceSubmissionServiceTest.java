package com.example.demo.place;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.service.PlaceSubmissionService;
import com.example.demo.place.service.PlaceSubmissionLookupService;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 접수 정책을 DB 없이 검증한다. 특히 기본정보 비저장과 대기 중복 허용을 확인한다. */
class PlaceSubmissionServiceTest {
    final PlaceSubmissionRepository submissions = mock(PlaceSubmissionRepository.class);
    final CuratedPlaceRepository places = mock(CuratedPlaceRepository.class);
    final PlaceSubmissionLookupRepository lookups = mock(PlaceSubmissionLookupRepository.class);
    final PlaceSubmissionLookupService lookupService = mock(PlaceSubmissionLookupService.class);
    final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    final com.example.demo.place.service.SubmissionPhotoStore photos = mock(com.example.demo.place.service.SubmissionPhotoStore.class);
    final PlaceSubmissionService service = new PlaceSubmissionService(submissions, places, lookups, lookupService, transactions, photos);

    @Test void photoSaveFailureRollsBackReceiptAndDoesNotStartLookup() {
        doThrow(new IllegalStateException("photo insert failed")).when(photos).save(any(), any());
        assertThrows(IllegalStateException.class, () -> service.submit(request("https://place.map.kakao.com/123", ReportedAvailabilityStatus.AVAILABLE)));
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
        verifyNoInteractions(lookupService);
    }

    PlaceSubmissionServiceTest() {
        when(submissions.currentDatabaseTime()).thenReturn(java.time.LocalDateTime.of(2026,9,21,12,0,0,123456000));
        when(transactions.getTransaction(any(TransactionDefinition.class))).thenAnswer(invocation -> new SimpleTransactionStatus());
    }

    @Test void lookupRunsAfterCommitAndItsFailureDoesNotFailReceipt() {
        doThrow(new IllegalStateException("provider unavailable")).when(lookupService).process(any(), any());
        assertEquals(ReviewStatus.PENDING, service.submit(request("https://place.map.kakao.com/123", ReportedAvailabilityStatus.AVAILABLE)).status());
        var order = inOrder(submissions, lookups, transactions, lookupService);
        order.verify(submissions).saveAndFlush(any());
        order.verify(lookups).saveAndFlush(any());
        order.verify(transactions).commit(any());
        order.verify(lookupService).process(any(), any());
    }

    @Test void receiptCommitFailureDoesNotStartLookup() {
        doThrow(new IllegalStateException("commit failed")).when(transactions).commit(any());
        assertThrows(IllegalStateException.class, () -> service.submit(request("https://place.map.kakao.com/123", ReportedAvailabilityStatus.AVAILABLE)));
        verifyNoInteractions(lookupService);
    }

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
        assertEquals(java.time.LocalDateTime.of(2026,9,21,12,0,0,123456000), stored.getCreatedAt());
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

    @Test void acceptsRegisteredPlaceAsUpdate() {
        when(places.existsByKakaoPlaceId("123")).thenReturn(true);
        assertEquals(ReviewStatus.PENDING, service.submit(request("https://place.map.kakao.com/123", ReportedAvailabilityStatus.AVAILABLE)).status());
        verify(submissions).saveAndFlush(any());
    }
}
