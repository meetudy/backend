package com.example.demo.place.repository;

import com.example.demo.place.entity.PlaceRating;
import com.example.demo.place.entity.PlaceRatingId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 익명 별점의 저장·내 점수·집계를 담당한다.
 * MySQL UPSERT로 동일 복합키의 동시 최초 입력도 한 행에 저장한다.
 * SQL은 JPA 변경 감지를 거치지 않으므로 엔티티를 관리 상태로 조회하지 않고 값만 읽는다.
 */
@Repository
public class PlaceRatingRepository {
    private final JdbcTemplate jdbc;

    public PlaceRatingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 기존 서비스 트랜잭션이 있으면 참여하여 장소 식별자 발급과 함께 롤백할 수 있다. */
    @Transactional
    public void upsert(PlaceRatingId id, int score) {
        // 네이티브 SQL은 엔티티 메서드를 호출하지 않으므로 쓰기 전에 명시적으로 검증한다.
        PlaceRating rating = new PlaceRating(id, score);
        jdbc.update("""
                INSERT INTO place_rating (place_identity_id, anonymous_identifier, score)
                VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE score = ?
                """, rating.getId().getPlaceIdentityId(), rating.getId().getAnonymousIdentifier(),
                rating.getScore(), rating.getScore());
    }

    /** 평가가 없으면 비어 있는 Optional을 반환하며, 조회 중 행을 생성하지 않는다. */
    @Transactional(readOnly = true)
    public Optional<Integer> findMyScore(PlaceRatingId id) {
        return jdbc.query("""
                SELECT score FROM place_rating
                WHERE place_identity_id = ? AND anonymous_identifier = ?
                """, (rs, rowNum) -> rs.getInt("score"),
                id.getPlaceIdentityId(), id.getAnonymousIdentifier()).stream().findFirst();
    }

    /** 평가가 없으면 평균 null·개수 0. 평균은 DB에서 소수 첫째 자리로 반올림한다. */
    @Transactional(readOnly = true)
    public Summary summarize(Long placeIdentityId) {
        return jdbc.queryForObject("""
                SELECT ROUND(AVG(score), 1) AS average_rating, COUNT(*) AS rating_count
                FROM place_rating WHERE place_identity_id = ?
                """, (rs, rowNum) -> new Summary(
                rs.getBigDecimal("average_rating"), rs.getLong("rating_count")), placeIdentityId);
    }

    /** 익명 식별정보를 포함하지 않는 현재 집계 결과. */
    public record Summary(BigDecimal averageRating, long ratingCount) {}
}
