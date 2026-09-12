-- 공통 장소 식별 추가의 복원 DB 전용 리허설. 원본/Flyway 자동 적용용이 아니다.
USE midpoint_restore_check_20260912;

CREATE TABLE place_identity (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    kakao_place_id VARCHAR(32),
    UNIQUE KEY uk_place_identity_kakao_id (kakao_place_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE curated_place ADD COLUMN place_identity_id BIGINT NULL;

-- 비어 있는 새 테이블의 최초 이전에서만 기존 PK를 복사해 연결을 결정적으로 만든다.
-- 이후 생성되는 공통 ID와 자체 장소 ID가 같아야 한다는 규칙은 아니다.
INSERT INTO place_identity (id, kakao_place_id)
SELECT id, kakao_place_id FROM curated_place ORDER BY id;

UPDATE curated_place SET place_identity_id = id;

ALTER TABLE curated_place
    MODIFY COLUMN place_identity_id BIGINT NOT NULL,
    ADD CONSTRAINT uk_curated_place_identity UNIQUE (place_identity_id),
    ADD CONSTRAINT fk_curated_place_identity
        FOREIGN KEY (place_identity_id) REFERENCES place_identity(id) ON DELETE RESTRICT;

-- 기존 kakao_place_id 및 기존 데이터/관계는 삭제하거나 변경하지 않는다.
SELECT COUNT(*) AS places, COUNT(DISTINCT place_identity_id) AS distinct_identities
FROM curated_place;
SELECT COUNT(*) AS missing_or_changed_identity
FROM curated_place p LEFT JOIN place_identity i ON i.id = p.place_identity_id
WHERE i.id IS NULL OR NOT (p.kakao_place_id <=> i.kakao_place_id);
