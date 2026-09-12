package com.example.demo.place;

import com.example.demo.place.client.PublicDataPlaceClient;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.service.PlaceSubmissionLookupService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.*;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 외부 호출의 트랜잭션 분리·실패 상태·전체 페이지 수집을 DB 없이 검증한다. */
class PlaceSubmissionLookupServiceTest {
    final PublicDataPlaceClient client = mock(PublicDataPlaceClient.class);
    final PlaceSubmissionLookupRepository lookups = mock(PlaceSubmissionLookupRepository.class);
    final PlaceSubmissionRepository submissions = mock(PlaceSubmissionRepository.class);
    final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    final AtomicBoolean inTransaction = new AtomicBoolean();
    final PlaceSubmission original = PlaceSubmission.anonymousKakao("123", "https://place.map.kakao.com/123")
            .facilities(ReportedPowerLevel.FEW, null, null, null, null).build();
    final PlaceSubmissionLookup lookup = PlaceSubmissionLookup.waiting(original);
    final PlaceSubmissionLookupService.Comparison comparison = new PlaceSubmissionLookupService.Comparison("카페", "서울 테스트로 1");
    final PublicDataPlaceClient.Place candidate = new PublicDataPlaceClient.Place("p1", "카페", "", "서울 테스트로 1",
            new BigDecimal("37.123456789"), new BigDecimal("127.123456789"));

    PlaceSubmissionLookupServiceTest() {
        when(transactions.getTransaction(any())).thenAnswer(call -> { inTransaction.set(true); return new SimpleTransactionStatus(); });
        doAnswer(call -> { inTransaction.set(false); return null; }).when(transactions).commit(any());
        doAnswer(call -> { inTransaction.set(false); return null; }).when(transactions).rollback(any());
        when(lookups.findForUpdate(1L)).thenReturn(Optional.of(lookup));
        when(submissions.findForReview(1L)).thenReturn(Optional.of(original));
    }
    PlaceSubmissionLookupService service(String districts) {
        return new PlaceSubmissionLookupService(client, lookups, submissions, transactions, districts, Duration.ofSeconds(8));
    }

    @Test void matchesOutsideTransactionAndPersistsOnlyPublicFields() {
        when(client.findCafePage(eq("11110"), eq(1), any())).thenAnswer(call -> {
            assertFalse(inTransaction.get());
            assertEquals(PlaceLookupStatus.PROCESSING, lookup.getStatus());
            return new PublicDataPlaceClient.Page("202606", 1, 1, false, List.of(candidate));
        });
        service("11110").process(1L, comparison);
        assertEquals(PlaceLookupStatus.MATCHED, lookup.getStatus());
        assertEquals(new BigDecimal("37.1234568"), lookup.getLatitude());
        assertEquals("p1", lookup.getPublicPlaceId());
        assertNull(original.getSubmittedName());
        assertEquals(ReviewStatus.PENDING, original.getStatus());
    }

    @Test void failedProviderMarksFailedInsteadOfLosingSubmission() {
        when(client.findCafePage(anyString(), anyInt(), any())).thenThrow(new IllegalStateException("secret-url"));
        service("11110").process(1L, comparison);
        assertEquals(PlaceLookupStatus.FAILED, lookup.getStatus());
        assertEquals(ReviewStatus.PENDING, original.getStatus());
    }

    @Test void missingComparisonDoesNotCallApi() {
        service("11110").process(1L, null);
        assertEquals(PlaceLookupStatus.NEEDS_REVIEW, lookup.getStatus());
        verifyNoInteractions(client);
    }

    @Test void failureOnLaterDistrictDoesNotAcceptEarlierMatch() {
        when(client.findCafePage(eq("11110"), eq(1), any())).thenReturn(new PublicDataPlaceClient.Page("202606", 1, 1, false, List.of(candidate)));
        when(client.findCafePage(eq("11140"), eq(1), any())).thenThrow(new IllegalStateException());
        service("11110,11140").process(1L, comparison);
        assertEquals(PlaceLookupStatus.FAILED, lookup.getStatus());
        assertNull(lookup.getPublicPlaceId());
    }

    @Test void repeatedProcessingDoesNotRepeatCalls() {
        lookup.start();
        lookup.needsReview();
        service("11110").process(1L, comparison);
        verifyNoInteractions(client);
    }

    @Test void deadlineAndIncompleteCountsCannotBecomeMatched() {
        var shortService = new PlaceSubmissionLookupService(client, lookups, submissions, transactions, "11110", Duration.ofNanos(1));
        shortService.process(1L, comparison);
        assertEquals(PlaceLookupStatus.FAILED, lookup.getStatus());
        verifyNoInteractions(client);
    }

    @Test void inconsistentTotalIsFailure() {
        when(client.findCafePage(anyString(), anyInt(), any())).thenReturn(new PublicDataPlaceClient.Page("202606", 1, 2, false, List.of(candidate)));
        service("11110").process(1L, comparison);
        assertEquals(PlaceLookupStatus.FAILED, lookup.getStatus());
    }
}
