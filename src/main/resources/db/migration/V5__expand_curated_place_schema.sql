-- 익명 신규 장소 제안·자체 장소·시설 수정 제보를 위한 확장 마이그레이션.
--
-- 이 버전은 expand 단계다. V2의 place·station_collection과 room의 Kakao 전용 컬럼을
-- 삭제하지 않는다. 현재 JPA 엔티티를 유지한 채 Flyway V5만 먼저 적용하고 부팅을 검증하기 위해서다.
-- GitHub 후보 39개와 관리자 계정도 여기서 적재하지 않는다. 초기 데이터는 V6에서 별도로 다룬다.


-- ---------------------------------------------------------------
-- 자체 장소: 승인된 기본정보와 시설 현재값
-- ---------------------------------------------------------------

CREATE TABLE curated_place (
    id                     BIGINT PRIMARY KEY AUTO_INCREMENT,
    name                   VARCHAR(100) NOT NULL,
    road_address           VARCHAR(200),
    place_type             VARCHAR(30)  NOT NULL,
    visibility_status      VARCHAR(20)  NOT NULL DEFAULT 'REVIEW_REQUIRED',

    -- Kakao 전체 응답을 복제하지 않는다. 중복 연결용 ID와 랜딩 URL만 선택적으로 보관한다.
    kakao_place_id         VARCHAR(32),
    kakao_place_url        VARCHAR(200),
    latitude               DECIMAL(10,7),
    longitude              DECIMAL(10,7),

    -- UNKNOWN은 시설이 없다는 뜻이 아니라 아직 승인된 현재값이 없다는 뜻이다.
    power_level            VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',
    seat_level             VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',
    wifi_status            VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',
    reservation_status     VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',
    size_level             VARCHAR(20)  NOT NULL DEFAULT 'UNKNOWN',

    basic_source_type      VARCHAR(20)  NOT NULL,
    basic_source_reference VARCHAR(500),
    basic_checked_at       DATETIME     NOT NULL,
    created_at             DATETIME     NOT NULL,
    updated_at             DATETIME     NOT NULL,

    UNIQUE KEY uk_curated_place_kakao_id (kakao_place_id),
    KEY idx_curated_place_visibility (visibility_status),

    CONSTRAINT chk_curated_place_type
        CHECK (place_type IN ('CAFE')),
    CONSTRAINT chk_curated_place_visibility
        CHECK (visibility_status IN ('ACTIVE', 'REVIEW_REQUIRED', 'HIDDEN')),
    CONSTRAINT chk_curated_place_power
        CHECK (power_level IN ('UNKNOWN', 'NONE', 'FEW', 'MANY')),
    CONSTRAINT chk_curated_place_seat
        CHECK (seat_level IN ('UNKNOWN', 'FEW', 'MEDIUM', 'MANY')),
    CONSTRAINT chk_curated_place_wifi
        CHECK (wifi_status IN ('UNKNOWN', 'AVAILABLE', 'UNAVAILABLE')),
    CONSTRAINT chk_curated_place_reservation
        CHECK (reservation_status IN ('UNKNOWN', 'AVAILABLE', 'UNAVAILABLE')),
    CONSTRAINT chk_curated_place_size
        CHECK (size_level IN ('UNKNOWN', 'SMALL', 'MEDIUM', 'LARGE')),
    CONSTRAINT chk_curated_place_source_type
        CHECK (basic_source_type IN (
            'DIRECT', 'OFFICIAL', 'GITHUB', 'PUBLIC_DATA', 'USER_SUBMISSION', 'OTHER'
        )),
    CONSTRAINT chk_curated_place_coordinates
        CHECK ((latitude IS NULL AND longitude IS NULL)
            OR (latitude IS NOT NULL AND longitude IS NOT NULL))
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- 논리 STATION은 메모리 StationIndex에만 있으므로 station_name에는 물리 FK를 걸지 않는다.
CREATE TABLE curated_place_station (
    curated_place_id              BIGINT      NOT NULL,
    station_name                  VARCHAR(50) NOT NULL,
    straight_line_distance_meters INT         NOT NULL,

    PRIMARY KEY (curated_place_id, station_name),
    KEY idx_curated_place_station_lookup
        (station_name, straight_line_distance_meters, curated_place_id),

    CONSTRAINT fk_curated_place_station_place
        FOREIGN KEY (curated_place_id)
        REFERENCES curated_place(id)
        ON DELETE CASCADE,
    CONSTRAINT chk_curated_place_station_distance
        CHECK (straight_line_distance_meters >= 0)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ---------------------------------------------------------------
-- 관리자: 일반 회원과 분리된 심사 전용 계정
-- ---------------------------------------------------------------

CREATE TABLE admin (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    login_id      VARCHAR(100) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(50)  NOT NULL,
    admin_status  VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME     NOT NULL,
    updated_at    DATETIME     NOT NULL,

    UNIQUE KEY uk_admin_login_id (login_id),

    CONSTRAINT chk_admin_status
        CHECK (admin_status IN ('ACTIVE', 'DISABLED'))
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ---------------------------------------------------------------
-- 신규 장소 제안: 익명 제출과 GitHub 초기 후보의 승인 전 원본
-- ---------------------------------------------------------------

CREATE TABLE place_submission (
    id                          BIGINT PRIMARY KEY AUTO_INCREMENT,
    submitted_name              VARCHAR(100) NOT NULL,
    submitted_road_address      VARCHAR(200) NOT NULL,
    submitted_kakao_place_id    VARCHAR(32),
    submitted_kakao_place_url   VARCHAR(200),
    submitted_latitude          DECIMAL(10,7),
    submitted_longitude         DECIMAL(10,7),

    -- NULL은 "없음"이 아니라 이 제출이 해당 항목에 답하지 않았다는 뜻이다.
    power_level                 VARCHAR(20),
    seat_level                  VARCHAR(20),
    wifi_status                 VARCHAR(20),
    reservation_status          VARCHAR(20),
    size_level                  VARCHAR(20),

    -- 익명 사용자는 계정 FK 없이 ANONYMOUS로만 기록한다.
    submitter_type              VARCHAR(20) NOT NULL,
    source_type                 VARCHAR(20),
    submission_status           VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    observed_at                 DATETIME,
    evidence_reference          VARCHAR(500),
    note                        VARCHAR(500),

    -- 승인 시 새로 만들거나 기존 중복 장소와 병합한 결과를 가리킨다.
    resolved_curated_place_id   BIGINT,
    reviewed_by_admin_id        BIGINT,
    reviewed_at                 DATETIME,
    rejection_reason            VARCHAR(500),
    created_at                  DATETIME NOT NULL,

    KEY idx_place_submission_pending (submission_status, created_at),
    KEY idx_place_submission_kakao (submitted_kakao_place_id, submission_status),
    KEY idx_place_submission_resolved_place (resolved_curated_place_id),

    CONSTRAINT fk_place_submission_place
        FOREIGN KEY (resolved_curated_place_id)
        REFERENCES curated_place(id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_place_submission_admin
        FOREIGN KEY (reviewed_by_admin_id)
        REFERENCES admin(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_place_submission_has_value
        CHECK (power_level IS NOT NULL
            OR seat_level IS NOT NULL
            OR wifi_status IS NOT NULL
            OR reservation_status IS NOT NULL
            OR size_level IS NOT NULL),
    CONSTRAINT chk_place_submission_submitter_type
        CHECK (submitter_type IN ('ANONYMOUS', 'GDG', 'ADMIN', 'SYSTEM')),
    CONSTRAINT chk_place_submission_source_type
        CHECK (source_type IS NULL OR source_type IN ('GITHUB', 'BLOG', 'OTHER')),
    CONSTRAINT chk_place_submission_system_source
        CHECK (submitter_type <> 'SYSTEM'
            OR (source_type IS NOT NULL AND evidence_reference IS NOT NULL)),
    CONSTRAINT chk_place_submission_source_reference
        CHECK (source_type IS NULL OR evidence_reference IS NOT NULL),
    CONSTRAINT chk_place_submission_status
        CHECK (submission_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_place_submission_coordinates
        CHECK ((submitted_latitude IS NULL AND submitted_longitude IS NULL)
            OR (submitted_latitude IS NOT NULL AND submitted_longitude IS NOT NULL)),
    CONSTRAINT chk_place_submission_power
        CHECK (power_level IS NULL OR power_level IN ('NONE', 'FEW', 'MANY')),
    CONSTRAINT chk_place_submission_seat
        CHECK (seat_level IS NULL OR seat_level IN ('FEW', 'MEDIUM', 'MANY')),
    CONSTRAINT chk_place_submission_wifi
        CHECK (wifi_status IS NULL OR wifi_status IN ('AVAILABLE', 'UNAVAILABLE')),
    CONSTRAINT chk_place_submission_reservation
        CHECK (reservation_status IS NULL
            OR reservation_status IN ('AVAILABLE', 'UNAVAILABLE')),
    CONSTRAINT chk_place_submission_size
        CHECK (size_level IS NULL OR size_level IN ('SMALL', 'MEDIUM', 'LARGE')),
    CONSTRAINT chk_place_submission_review_state
        CHECK (
            (submission_status = 'PENDING'
                AND resolved_curated_place_id IS NULL
                AND reviewed_by_admin_id IS NULL
                AND reviewed_at IS NULL
                AND rejection_reason IS NULL)
            OR
            (submission_status = 'APPROVED'
                AND resolved_curated_place_id IS NOT NULL
                AND reviewed_by_admin_id IS NOT NULL
                AND reviewed_at IS NOT NULL
                AND rejection_reason IS NULL)
            OR
            (submission_status = 'REJECTED'
                AND resolved_curated_place_id IS NULL
                AND reviewed_by_admin_id IS NOT NULL
                AND reviewed_at IS NOT NULL
                AND rejection_reason IS NOT NULL)
        )
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ---------------------------------------------------------------
-- 시설 수정 제보: 승인된 자체 장소에 대한 부분 변경 원본
-- ---------------------------------------------------------------

CREATE TABLE facility_report (
    id                       BIGINT PRIMARY KEY AUTO_INCREMENT,
    curated_place_id         BIGINT      NOT NULL,
    submitter_type           VARCHAR(20) NOT NULL,
    source_type              VARCHAR(20),
    report_status            VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    observed_at              DATETIME,
    evidence_reference       VARCHAR(500),
    note                     VARCHAR(500),

    -- NULL인 값은 승인 시 curated_place의 기존 현재값을 덮지 않는다.
    power_level              VARCHAR(20),
    seat_level               VARCHAR(20),
    wifi_status              VARCHAR(20),
    reservation_status       VARCHAR(20),
    size_level               VARCHAR(20),

    reviewed_by_admin_id     BIGINT,
    reviewed_at              DATETIME,
    rejection_reason         VARCHAR(500),
    created_at               DATETIME NOT NULL,

    KEY idx_facility_report_place (curated_place_id, created_at),
    KEY idx_facility_report_pending (report_status, created_at),

    CONSTRAINT fk_facility_report_place
        FOREIGN KEY (curated_place_id)
        REFERENCES curated_place(id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_facility_report_admin
        FOREIGN KEY (reviewed_by_admin_id)
        REFERENCES admin(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_facility_report_has_value
        CHECK (power_level IS NOT NULL
            OR seat_level IS NOT NULL
            OR wifi_status IS NOT NULL
            OR reservation_status IS NOT NULL
            OR size_level IS NOT NULL),
    CONSTRAINT chk_facility_report_submitter_type
        CHECK (submitter_type IN ('ANONYMOUS', 'GDG', 'ADMIN', 'SYSTEM')),
    CONSTRAINT chk_facility_report_source_type
        CHECK (source_type IS NULL OR source_type IN ('GITHUB', 'BLOG', 'OTHER')),
    CONSTRAINT chk_facility_report_system_source
        CHECK (submitter_type <> 'SYSTEM'
            OR (source_type IS NOT NULL AND evidence_reference IS NOT NULL)),
    CONSTRAINT chk_facility_report_source_reference
        CHECK (source_type IS NULL OR evidence_reference IS NOT NULL),
    CONSTRAINT chk_facility_report_status
        CHECK (report_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_facility_report_power
        CHECK (power_level IS NULL OR power_level IN ('NONE', 'FEW', 'MANY')),
    CONSTRAINT chk_facility_report_seat
        CHECK (seat_level IS NULL OR seat_level IN ('FEW', 'MEDIUM', 'MANY')),
    CONSTRAINT chk_facility_report_wifi
        CHECK (wifi_status IS NULL OR wifi_status IN ('AVAILABLE', 'UNAVAILABLE')),
    CONSTRAINT chk_facility_report_reservation
        CHECK (reservation_status IS NULL
            OR reservation_status IN ('AVAILABLE', 'UNAVAILABLE')),
    CONSTRAINT chk_facility_report_size
        CHECK (size_level IS NULL OR size_level IN ('SMALL', 'MEDIUM', 'LARGE')),
    CONSTRAINT chk_facility_report_review_state
        CHECK (
            (report_status = 'PENDING'
                AND reviewed_by_admin_id IS NULL
                AND reviewed_at IS NULL
                AND rejection_reason IS NULL)
            OR
            (report_status = 'APPROVED'
                AND reviewed_by_admin_id IS NOT NULL
                AND reviewed_at IS NOT NULL
                AND rejection_reason IS NULL)
            OR
            (report_status = 'REJECTED'
                AND reviewed_by_admin_id IS NOT NULL
                AND reviewed_at IS NOT NULL
                AND rejection_reason IS NOT NULL)
        )
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ---------------------------------------------------------------
-- room 확정 장소: CURATED와 KAKAO_LIVE를 공통 스냅샷으로 표현
-- ---------------------------------------------------------------

ALTER TABLE room
    ADD COLUMN confirmed_place_source VARCHAR(20) NULL
        AFTER confirmed_station,
    ADD COLUMN confirmed_place_source_id VARCHAR(64) NULL
        AFTER confirmed_place_source,
    ADD COLUMN confirmed_place_address VARCHAR(200) NULL
        AFTER confirmed_place_url,
    ADD COLUMN confirmed_place_latitude DECIMAL(10,7) NULL
        AFTER confirmed_place_address,
    ADD COLUMN confirmed_place_longitude DECIMAL(10,7) NULL
        AFTER confirmed_place_latitude,
    ADD CONSTRAINT chk_room_place_source
        CHECK (confirmed_place_source IS NULL
            OR confirmed_place_source IN ('CURATED', 'KAKAO_LIVE')),
    ADD CONSTRAINT chk_room_place_coordinates
        CHECK ((confirmed_place_latitude IS NULL AND confirmed_place_longitude IS NULL)
            OR (confirmed_place_latitude IS NOT NULL AND confirmed_place_longitude IS NOT NULL));

-- V2에서 이미 확정한 Kakao 장소가 있다면 새 공통 출처·ID 스냅샷에도 복사한다.
-- 기존 컬럼은 JPA 전환이 끝날 때까지 유지한다.
UPDATE room
SET confirmed_place_source = 'KAKAO_LIVE',
    confirmed_place_source_id = confirmed_place_kakao_id
WHERE confirmed_place_kakao_id IS NOT NULL;
