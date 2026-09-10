-- 제안 원본과 분리한 공공데이터 자동 조회의 최신 상태. 승인 결과가 아니다.
-- 기존 제안은 자동 등록하지 않는다. 접수/작업 연결은 후속 구현한다.
CREATE TABLE place_submission_lookup (
    submission_id BIGINT PRIMARY KEY,
    lookup_status VARCHAR(20) NOT NULL,
    public_place_id VARCHAR(50),
    matched_name VARCHAR(200),
    matched_road_address VARCHAR(300),
    latitude DECIMAL(10,7),
    longitude DECIMAL(10,7),
    data_reference_month CHAR(6),
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    CONSTRAINT fk_submission_lookup FOREIGN KEY (submission_id)
        REFERENCES place_submission(id) ON DELETE CASCADE,
    CONSTRAINT chk_submission_lookup_status CHECK (
        lookup_status IN ('WAITING', 'PROCESSING', 'MATCHED', 'NEEDS_REVIEW', 'FAILED')),
    CONSTRAINT chk_submission_lookup_result CHECK (
        (lookup_status = 'MATCHED' AND public_place_id IS NOT NULL AND matched_name IS NOT NULL
         AND matched_road_address IS NOT NULL AND latitude IS NOT NULL AND longitude IS NOT NULL
         AND data_reference_month IS NOT NULL)
        OR (lookup_status <> 'MATCHED' AND public_place_id IS NULL AND matched_name IS NULL
         AND matched_road_address IS NULL AND latitude IS NULL AND longitude IS NULL
         AND data_reference_month IS NULL)),
    CONSTRAINT chk_submission_lookup_coordinates CHECK (
        (latitude IS NULL AND longitude IS NULL)
        OR (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180)),
    KEY idx_submission_lookup_work (lookup_status, updated_at)
);
