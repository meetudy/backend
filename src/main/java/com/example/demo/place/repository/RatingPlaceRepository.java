package com.example.demo.place.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/** 별점 대상의 공통 식별자와 공개 상태를 확인한다. 외부 표시 정보는 저장하지 않는다. */
@Repository
public class RatingPlaceRepository {
    private final JdbcTemplate jdbc;

    public RatingPlaceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final String TARGET = """
            SELECT i.id, i.kakao_place_id, c.visibility_status
            FROM place_identity i LEFT JOIN curated_place c ON c.place_identity_id = i.id
            """;

    public Optional<Target> findById(long id) {
        return find(TARGET + " WHERE i.id = ?", id);
    }

    public Optional<Target> findByKakaoId(String id) {
        return find(TARGET + " WHERE i.kakao_place_id = ?", id);
    }

    /** 목록의 외부 ID 연결을 한 번에 읽는다. 조회만으로 공통 ID를 발급하지 않는다. */
    public java.util.Map<String, Long> findIdentityIdsByKakaoIds(java.util.Collection<String> ids) {
        if (ids.isEmpty()) return java.util.Map.of();
        var parameters = java.util.List.copyOf(new java.util.LinkedHashSet<>(ids));
        var placeholders = String.join(",", java.util.Collections.nCopies(parameters.size(), "?"));
        var rows = jdbc.query("SELECT id, kakao_place_id FROM place_identity WHERE kakao_place_id IN ("
                        + placeholders + ")",
                (rs, row) -> java.util.Map.entry(rs.getString("kakao_place_id"), rs.getLong("id")),
                parameters.toArray());
        return rows.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                java.util.Map.Entry::getKey, java.util.Map.Entry::getValue));
    }

    private Optional<Target> find(String sql, Object value) {
        return jdbc.query(sql, (rs, row) -> new Target(rs.getLong("id"),
                rs.getString("kakao_place_id"), rs.getString("visibility_status")), value)
                .stream().findFirst();
    }

    /** 호출자의 쓰기 트랜잭션 안에서 관리자 승인과 같은 식별자→장소 순서로 잠근다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Target> lockById(long id) {
        var identity = jdbc.query("SELECT id, kakao_place_id FROM place_identity WHERE id = ? FOR UPDATE",
                (rs, row) -> new Target(rs.getLong("id"), rs.getString("kakao_place_id"), null), id)
                .stream().findFirst();
        if (identity.isEmpty()) return Optional.empty();
        var status = jdbc.query("SELECT visibility_status FROM curated_place WHERE place_identity_id = ? FOR UPDATE",
                (rs, row) -> rs.getString("visibility_status"), id).stream().findFirst().orElse(null);
        return Optional.of(new Target(id, identity.get().kakaoPlaceId(), status));
    }

    /** 호출자의 트랜잭션에 참여하며 UNIQUE 제약으로 동일 외부 ID의 발급을 직렬화한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long getOrCreate(String kakaoId) {
        jdbc.update("""
                INSERT INTO place_identity(kakao_place_id) VALUES (?)
                ON DUPLICATE KEY UPDATE kakao_place_id = ?
                """, kakaoId, kakaoId);
        return jdbc.queryForObject("SELECT id FROM place_identity WHERE kakao_place_id = ? FOR UPDATE",
                Long.class, kakaoId);
    }

    /** status가 null이면 자체 장소 행이 없는 외부 전용 식별자다. */
    public record Target(long id, String kakaoPlaceId, String status) {
        public boolean curated() { return status != null; }
        public boolean active() { return "ACTIVE".equals(status); }
    }
}
