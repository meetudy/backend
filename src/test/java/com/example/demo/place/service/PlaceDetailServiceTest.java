package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.*;
import com.example.demo.place.repository.RatingPlaceRepository.Target;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 상세 조합·비공개 차단·조회 중 ID 비생성·외부 대기 전후 읽기 경계를 검증한다. */
class PlaceDetailServiceTest {
    private final RatingPlaceRepository identities = mock(RatingPlaceRepository.class);
    private final CuratedPlaceRepository places = mock(CuratedPlaceRepository.class);
    private final SubmissionPhotoStore photos = mock(SubmissionPhotoStore.class);
    private final PlaceRatingRepository ratings = mock(PlaceRatingRepository.class);
    private final ExternalPlaceResolver external = mock(ExternalPlaceResolver.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final PlaceDetailService service = new PlaceDetailService(identities, places, photos, ratings, external, manager);

    @BeforeEach void setup() {
        when(manager.getTransaction(any())).thenAnswer(call -> {
            assertTrue(((TransactionDefinition) call.getArgument(0)).isReadOnly());
            return new SimpleTransactionStatus();
        });
        when(external.resolve("강남", "123")).thenReturn(new ExternalPlaceResolver.ResolvedPlace(
                "123", "외부 이름", "외부 주소", new BigDecimal("37.5"), new BigDecimal("127"), "unused"));
        when(ratings.summarize(7L)).thenReturn(new PlaceRatingRepository.Summary(new BigDecimal("4.3"), 3));
    }

    private CuratedPlace own() {
        var place = CuratedPlace.createReviewRequired("승인 이름", "승인 주소", BasicSourceType.DIRECT,
                "검수", LocalDateTime.of(2026, 9, 22, 12, 0));
        place.activate();
        place.applyApprovedDescription("승인 설명");
        place.updateFacilities(PowerLevel.MANY, SeatLevel.MEDIUM, AvailabilityStatus.AVAILABLE,
                AvailabilityStatus.UNAVAILABLE, SizeLevel.MEDIUM);
        when(places.findByPlaceIdentityId(7L)).thenReturn(Optional.of(place));
        when(photos.publicIds(7L)).thenReturn(List.of(42L, 9L));
        return place;
    }

    @Test void activeOwnPlaceCombinesApprovedDataPhotosAndRatingsWithoutExternalCall() {
        own();
        when(identities.findById(7L)).thenReturn(Optional.of(new Target(7, "123", "ACTIVE")));
        var result = service.find(7L, null, null);
        assertEquals(7L, result.placeId());
        assertEquals("승인 이름", result.name());
        assertEquals("승인 주소", result.address());
        assertEquals("승인 설명", result.description());
        assertEquals(List.of(42L, 9L), result.photos().stream().map(p -> p.id()).toList());
        assertEquals("/api/place-photos/42", result.photos().getFirst().url());
        assertEquals(PowerLevel.MANY, result.facilities().powerLevel());
        assertEquals(AvailabilityStatus.UNAVAILABLE, result.facilities().reservationStatus());
        assertEquals(new BigDecimal("4.3"), result.averageRating());
        assertEquals(3, result.ratingCount());
        assertNull(result.latitude()); // 좌표 없는 자체 장소도 상세 기본정보는 조회 가능하다.
        verifyNoInteractions(external);
    }

    @Test void ownPlaceWinsEvenWhenRequestedByKakaoId() {
        own();
        when(identities.findByKakaoId("123")).thenReturn(Optional.of(new Target(7, "123", "ACTIVE")));
        assertEquals("승인 이름", service.find(null, "123", "강남").name());
        verifyNoInteractions(external);
    }

    @Test void externalWithoutIdentityHasNoApprovedDataAndDoesNotCreateAnything() {
        var result = service.find(null, "123", "강남");
        assertNull(result.placeId());
        assertEquals("외부 이름", result.name());
        assertEquals(new BigDecimal("37.5"), result.latitude());
        assertTrue(result.photos().isEmpty());
        assertNull(result.description());
        assertEquals(PowerLevel.UNKNOWN, result.facilities().powerLevel());
        assertEquals(AvailabilityStatus.UNKNOWN, result.facilities().wifiStatus());
        assertNull(result.averageRating());
        assertEquals(0, result.ratingCount());
        verify(identities, never()).getOrCreate(any());
        verify(identities, never()).lockById(anyLong());
        verifyNoInteractions(places, photos, ratings);
        var order = inOrder(manager, external);
        order.verify(manager).getTransaction(any());
        order.verify(manager).commit(any());
        order.verify(external).resolve("강남", "123");
        order.verify(manager).getTransaction(any());
        order.verify(manager).commit(any());
    }

    @Test void externalCommonIdUsesKakaoConnectionAndStoredRatings() {
        when(identities.findById(7L)).thenReturn(Optional.of(new Target(7, "123", null)));
        var result = service.find(7L, null, "강남");
        assertEquals(7L, result.placeId());
        assertEquals(3, result.ratingCount());
        verify(external).resolve("강남", "123");
        verify(identities, never()).getOrCreate(any());
    }

    @ParameterizedTest @ValueSource(strings = {"HIDDEN", "REVIEW_REQUIRED"})
    void rejectsNonPublicPlaceByBothIdentifiers(String status) {
        var target = Optional.of(new Target(7, "123", status));
        when(identities.findById(7L)).thenReturn(target);
        when(identities.findByKakaoId("123")).thenReturn(target);
        error(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.find(7L, null, null));
        error(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.find(null, "123", "강남"));
        verifyNoInteractions(external, photos, ratings);
    }

    @Test void missingExplicitIdIsNotTreatedAsNewExternalPlace() {
        error(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.find(999L, null, "강남"));
        verifyNoInteractions(external);
    }

    @Test void invalidSelectorsAreRejectedBeforeAnyLookup() {
        error(ErrorCode.INVALID_PARAMETER, () -> service.find(null, null, null));
        error(ErrorCode.INVALID_PARAMETER, () -> service.find(7L, "123", "강남"));
        error(ErrorCode.INVALID_PARAMETER, () -> service.find(0L, null, null));
        error(ErrorCode.INVALID_PARAMETER, () -> service.find(null, "invalid", "강남"));
        verifyNoInteractions(manager, identities, external);
    }

    @Test void externalIdentityWithoutKakaoConnectionIsUnavailable() {
        when(identities.findById(7L)).thenReturn(Optional.of(new Target(7, null, null)));
        error(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.find(7L, null, "강남"));
        verifyNoInteractions(external);
    }

    @Test void approvalWhileSearchingMakesApprovedDataWin() {
        own();
        when(identities.findByKakaoId("123")).thenReturn(Optional.empty(), Optional.of(new Target(7, "123", "ACTIVE")));
        var result = service.find(null, "123", "강남");
        assertEquals("승인 이름", result.name());
        assertEquals(7L, result.placeId());
    }

    @Test void hidingWhileSearchingIsRechecked() {
        when(identities.findByKakaoId("123")).thenReturn(Optional.empty(), Optional.of(new Target(7, "123", "HIDDEN")));
        error(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.find(null, "123", "강남"));
        verifyNoInteractions(photos, ratings);
    }

    @Test void identityCreatedByAnotherRequestIsUsedWithoutCreatingAnother() {
        when(identities.findByKakaoId("123")).thenReturn(Optional.empty(), Optional.of(new Target(7, "123", null)));
        assertEquals(7L, service.find(null, "123", "강남").placeId());
        verify(identities, never()).getOrCreate(any());
    }

    @Test void changedExternalConnectionCannotMixCoordinatesWithAnotherPlace() {
        when(identities.findById(7L)).thenReturn(Optional.of(new Target(7, "123", null)),
                Optional.of(new Target(7, "456", null)));
        error(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.find(7L, null, "강남"));
    }

    @Test void externalFailuresPropagateWithoutFakeCoordinatesOrPartialDetails() {
        for (var code : new ErrorCode[]{ErrorCode.PLACE_PROVIDER_UNAVAILABLE, ErrorCode.PLACE_NOT_IN_SEARCH_RESULTS,
                ErrorCode.INVALID_PARAMETER, ErrorCode.STATION_NOT_FOUND}) {
            doThrow(new BusinessException(code)).when(external).resolve("강남", "123");
            error(code, () -> service.find(null, "123", "강남"));
        }
        verifyNoInteractions(photos, ratings);
    }

    @Test void currentEntityVisibilityIsAlsoChecked() {
        own().hide();
        when(identities.findById(7L)).thenReturn(Optional.of(new Target(7, "123", "ACTIVE")));
        error(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.find(7L, null, null));
        verifyNoInteractions(photos, ratings);
    }

    private void error(ErrorCode code, Runnable action) {
        assertEquals(code, assertThrows(BusinessException.class, action::run).getErrorCode());
    }
}
