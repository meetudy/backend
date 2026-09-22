-- 장소별 익명 평가자의 현재 점수 하나만 저장한다. 재평가 이력은 쌓지 않는다.
CREATE TABLE place_rating (
    place_identity_id BIGINT NOT NULL,
    anonymous_identifier CHAR(36) NOT NULL,
    score INT NOT NULL,
    PRIMARY KEY (place_identity_id, anonymous_identifier),
    CONSTRAINT fk_place_rating_identity
        FOREIGN KEY (place_identity_id) REFERENCES place_identity(id) ON DELETE RESTRICT,
    CONSTRAINT chk_place_rating_score CHECK (score BETWEEN 1 AND 5)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
