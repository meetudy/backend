-- 공통 장소 식별 추가. 기존 장소 PK, 카카오 ID 컬럼 및 모든 기존 관계는 보존한다.
-- JPA 조회 전환과 함께 적용한다. 이전 검증이 끝나기 전 기존 컬럼은 제거하지 않는다.
CREATE TABLE place_identity (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    kakao_place_id VARCHAR(32),
    UNIQUE KEY uk_place_identity_kakao_id (kakao_place_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE curated_place ADD COLUMN place_identity_id BIGINT NULL;

-- 새 테이블의 최초 이전에서만 기존 PK를 복사한다. 두 ID가 영구히 같다는 규칙은 아니다.
INSERT INTO place_identity (id, kakao_place_id)
SELECT id, kakao_place_id FROM curated_place ORDER BY id;

UPDATE curated_place SET place_identity_id = id;

ALTER TABLE curated_place
    MODIFY COLUMN place_identity_id BIGINT NOT NULL,
    ADD CONSTRAINT uk_curated_place_identity UNIQUE (place_identity_id),
    ADD CONSTRAINT fk_curated_place_identity
        FOREIGN KEY (place_identity_id) REFERENCES place_identity(id) ON DELETE RESTRICT;
