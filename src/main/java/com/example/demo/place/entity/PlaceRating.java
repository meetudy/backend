package com.example.demo.place.entity;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * 장소별 익명 사용자의 현재 별점. 재평가 시 식별자는 유지하고 점수만 변경한다.
 * 생성과 수정 모두에서 점수 범위를 검사하여 잘못된 상태를 막는다.
 */
@Entity
@Table(name = "place_rating")
public class PlaceRating {

    @EmbeddedId
    private PlaceRatingId id;

    @Column(name = "score", nullable = false)
    private int score;

    /** JPA가 저장된 행을 복원할 때 사용한다. */
    protected PlaceRating() {}

    public PlaceRating(PlaceRatingId id, int score) {
        if (id == null) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        this.id = id;
        changeScore(score);
    }

    /** 검증에 실패하면 기존 점수는 유지한다. */
    public void changeScore(int score) {
        if (score < 1 || score > 5) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "별점은 정수 1~5점이어야 한다");
        }
        this.score = score;
    }

    public PlaceRatingId getId() { return id; }
    public int getScore() { return score; }
}
