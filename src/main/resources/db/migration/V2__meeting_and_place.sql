-- 모임(room·participant)과 장소 캐시(place·station_collection).
-- 설계 근거는 docs/erd.md, 용어·타입 표준은 docs/domain.md.
--
-- ⚠ V1 과 달리 DROP TABLE 을 쓰지 않는다. V1 이 적재한 801노드/1,900간선을 날린다.
--    이미 적용된 마이그레이션은 수정 금지 (CLAUDE.md §4).
--
-- ⚠ vote 테이블은 만들지 않는다 — 설문 결과로 투표 기능이 MVP 에서 제외됐다 (§1).
--
-- 역명(station_name)은 FK 가 아니다. 참조할 "역" 테이블이 없기 때문이다 —
-- DB 에 있는 것은 station_nodes 801행 = (역, 노선) 노드뿐이고,
-- 658개 역은 StationIndex 가 부팅 시 메모리에서 만든다.
-- 유일한 예외가 place → station_collection 이다 (아래 참고).


-- ---------------------------------------------------------------
-- 모임
-- ---------------------------------------------------------------

CREATE TABLE room (
    id                       BIGINT PRIMARY KEY AUTO_INCREMENT,

    -- 초대 링크에 실리는 값. 순번이면 남의 방을 훑을 수 있으므로 랜덤이어야 한다.
    code                     VARCHAR(16)  NOT NULL,

    title                    VARCHAR(100) NOT NULL,

    -- 확정 권한. 생성 응답에서만 내려주고 이후 조회에는 절대 싣지 않는다.
    -- 대리 입력이 있어서 "입력한 사람"이 여러 명일 수 있기 때문에 생성자 기준으로 잡았다.
    host_token               CHAR(36)     NOT NULL,

    -- OPEN / CONFIRMED. MySQL ENUM 이 아니라 VARCHAR 다 —
    -- ENUM 은 값을 추가할 때 ALTER TABLE 이 필요하고, JPA 매핑도 번거롭다.
    status                   VARCHAR(20)  NOT NULL DEFAULT 'OPEN',

    -- 확정 정보는 place 를 FK 로 참조하지 않고 값을 복사한다(스냅샷).
    -- place 는 TTL 로 지워지는 캐시라, FK 로 걸면 캐시 만료 시 확정 기록이 사라진다.
    -- 확정은 "그 시점의 사실"이므로 캐시 수명과 무관해야 한다.
    confirmed_station        VARCHAR(50),
    confirmed_place_kakao_id VARCHAR(32),
    confirmed_place_name     VARCHAR(100),
    confirmed_place_url      VARCHAR(200),
    confirmed_at             DATETIME,

    created_at               DATETIME     NOT NULL,

    -- NULL 을 허용하지 않는다. 허용하면 그 방은 정리 배치가 영원히 안 지운다.
    expires_at               DATETIME     NOT NULL,

    UNIQUE KEY uk_room_code (code),
    KEY idx_room_expires (expires_at)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


CREATE TABLE participant (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    room_id      BIGINT      NOT NULL,

    -- 같은 방 안에서만 유일하면 된다. 논리 모델에서는 부분키다.
    nickname     VARCHAR(30) NOT NULL,

    -- 출발역. StationIndex 가 만든 이름과 정확히 같아야 한다.
    -- 동명이역은 '양평(5호선)' 처럼 노선 접미사가 붙는다 (question.md Q18).
    station_name VARCHAR(50) NOT NULL,

    created_at   DATETIME    NOT NULL,

    -- room_id 단독 인덱스를 따로 두지 않는다.
    -- 이 복합 UNIQUE 의 leftmost prefix 로 room_id 조회가 이미 커버된다.
    UNIQUE KEY uk_participant_room_nickname (room_id, nickname),

    CONSTRAINT fk_participant_room
        FOREIGN KEY (room_id) REFERENCES room(id) ON DELETE CASCADE
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ---------------------------------------------------------------
-- 장소 캐시
--
-- station_collection 을 place 보다 먼저 만든다. place 가 이쪽을 참조한다.
-- ---------------------------------------------------------------

CREATE TABLE station_collection (
    -- 대리키를 두지 않았다. 역명이 자연키이고 행이 658개를 넘지 않는다.
    station_name VARCHAR(50) PRIMARY KEY,
    collected_at DATETIME    NOT NULL,

    -- 논리적으로는 place 를 세면 나오는 파생값이지만,
    -- 매 요청마다 COUNT(*) 하지 않으려고 저장한다.
    place_count  INT         NOT NULL DEFAULT 0
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
-- 이 테이블이 따로 있는 이유:
--   "place 행이 0개" 가  · 아직 수집 안 함  · 수집했는데 주변에 아무것도 없었음
--   둘 중 무엇인지 구분되지 않으면 빈 역을 매 요청마다 다시 수집한다.


CREATE TABLE place (
    id                  BIGINT PRIMARY KEY AUTO_INCREMENT,

    station_name        VARCHAR(50)  NOT NULL,
    kakao_id            VARCHAR(32)  NOT NULL,

    name                VARCHAR(100) NOT NULL,
    category_name       VARCHAR(100),
    category_group_code VARCHAR(10),
    tier                TINYINT,

    latitude            DECIMAL(10,7),
    longitude           DECIMAL(10,7),
    road_address        VARCHAR(200),
    place_url           VARCHAR(200),
    phone               VARCHAR(30),

    -- ⚠ NULL = "모름" 이다. false 가 아니다.
    --    Kakao Local API 는 콘센트·와이파이·좌석을 주지 않는다.
    --    NOT NULL DEFAULT FALSE 로 두면 "없음"이라고 단언하는 셈이라,
    --    필터를 걸었을 때 멀쩡한 카페가 전부 사라진다.
    has_wifi            BOOLEAN,
    has_power           BOOLEAN,
    reservable          BOOLEAN,

    -- 시설 정보의 출처. NULL / CATEGORY(카테고리로 추정) / MANUAL(사람이 확인)
    feature_source      VARCHAR(20),
    feature_updated_at  DATETIME,

    fetched_at          DATETIME     NOT NULL,

    -- 두 역 사이의 카페는 양쪽 수집 결과에 모두 잡힌다.
    -- kakao_id 단독 UNIQUE 면 두 번째 저장에서 충돌한다.
    UNIQUE KEY uk_place_station_kakao (station_name, kakao_id),

    -- tier 필터 조회용. station_name 단독 조회도 leftmost prefix 로 커버된다.
    KEY idx_place_station_tier (station_name, tier),

    -- 유일하게 FK 가 걸리는 곳. station_collection.station_name 이 PK 라 참조 대상이 된다.
    -- place 는 반드시 수집을 통해서만 생기므로 수집 이력 없는 place 는 존재할 수 없고,
    -- 이 제약이 저장 순서(collection upsert → place insert)를 강제한다.
    -- 캐시 갱신은 역 단위로 통째로 지우므로 CASCADE 가 맞다.
    CONSTRAINT fk_place_collection
        FOREIGN KEY (station_name) REFERENCES station_collection(station_name) ON DELETE CASCADE
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
