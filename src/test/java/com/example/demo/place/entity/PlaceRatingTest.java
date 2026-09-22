package com.example.demo.place.entity;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** DB 없이 별점 생성·수정의 범위와 수정 실패 시 기존 상태 보존을 검증한다. */
class PlaceRatingTest {
    private final PlaceRatingId id = new PlaceRatingId(
            123L, "550e8400-e29b-41d4-a716-446655440000");

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void acceptsValidScoresOnCreationAndChange(int score) {
        PlaceRating rating = new PlaceRating(id, score);
        assertEquals(score, rating.getScore());

        rating.changeScore(6 - score);
        assertEquals(6 - score, rating.getScore());
        assertEquals(id, rating.getId());
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 6, Integer.MAX_VALUE})
    void rejectsInvalidInitialScore(int score) {
        BusinessException error = assertThrows(BusinessException.class,
                () -> new PlaceRating(id, score));
        assertEquals(ErrorCode.INVALID_PARAMETER, error.getErrorCode());
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 6, Integer.MAX_VALUE})
    void preservesExistingRatingWhenChangeFails(int score) {
        PlaceRating rating = new PlaceRating(id, 4);
        BusinessException error = assertThrows(BusinessException.class,
                () -> rating.changeScore(score));
        assertEquals(ErrorCode.INVALID_PARAMETER, error.getErrorCode());
        assertEquals(4, rating.getScore());
        assertEquals(id, rating.getId());
    }

    @Test
    void repeatedScoreKeepsIdentityAndScore() {
        PlaceRating rating = new PlaceRating(id, 4);
        rating.changeScore(4);
        assertEquals(id, rating.getId());
        assertEquals(4, rating.getScore());
    }

    @Test
    void rejectsMissingKey() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> new PlaceRating(null, 4));
        assertEquals(ErrorCode.INVALID_PARAMETER, error.getErrorCode());
    }
}
