# 현행 관계 모델 — V21 / 2026-09-23

기준은 src/main/resources/db/migration의 V1~V21이다. AWS V21 적용은 사용자 출력으로 확인했으며 이번 정비에서는 서버 DB에 접속하거나 변경하지 않았다. 소스에 선언된 **18개 테이블·164개 컬럼·15개 FK**를 기준으로 DBML과 Chen을 다시 맞췄다.

| 문서 | 읽는 목적 |
|---|---|
| [DBML](erd.dbml) | 전체 물리 컬럼·타입·NULL·기본값·PK·명시 인덱스·CHECK·FK 확인 |
| [Chen 도식](erd-chen.drawio) | 8쪽으로 나눈 관계·카디널리티·주요 식별자 확인. 모든 속성을 나열한 도식은 아님 |
| 이 문서의 현행 본문 | 관계 요약과 API 식별자 대응, 현재 사용 범위 확인 |
| 하단 접힌 이전 기록 | 과거 목표와 결정 경위. 현재 물리 모델로 사용하지 않음 |

## 전체 관계

```mermaid
erDiagram
    room ||--o{ participant : contains
    place_identity ||--o| curated_place : identifies
    place_identity ||--o{ place_rating : rated
    curated_place ||--o{ curated_place_station : near
    curated_place o|--o{ place_submission : resolves
    admin o|--o{ place_submission : reviews
    place_submission ||--o| place_submission_lookup : compared
    place_submission ||--o{ place_submission_photo : contains
    curated_place ||--o{ facility_report : legacy
    admin o|--o{ facility_report : reviews
    place_submission ||--o| submission_notification_receipt : notified
    submission_notification_job ||--o{ submission_notification_receipt : includes
    station_nodes ||--o{ station_edges : from_node
    station_nodes ||--o{ station_edges : to_node
    station_collection ||--o{ place : legacy_collection
    submission_notification_activation {
        tinyint id PK "CHECK id = 1; 독립 singleton"
    }
```

station_nodes/station_edges는 지하철 원천 데이터다. 알림 활성화는 독립 singleton 테이블이다. legacy place/station_collection과 모임 확정 컬럼은 남아 있으나 현재 장소 캐시·확정 API로 사용하지 않는다.

## 장소 식별자와 API 연결

| 값 | 의미 | 연결 규칙 |
|---|---|---|
| curated_place.id | 자체 장소 행 PK | 목록 CURATED.sourceId에 사용 |
| place_identity.id | 자체·외부 공통 장소 PK | 목록·상세·별점의 placeId에 사용 |
| curated_place.place_identity_id | 공통 장소 FK | NOT NULL UNIQUE. 자체 장소당 공통 장소 1개, 공통 장소당 자체 장소 0~1개 |
| place_identity.kakao_place_id | 외부 카카오 식별자 | nullable UNIQUE. 카카오 DB에 걸린 외래키는 아님 |

예를 들어 자체 PK가7이고 연결된 공통 PK가12라면 목록은 sourceId="7", placeId=12를 반환하고 상세에는 placeId=12를 보낸다. 기존 PK를 바꾸거나 별점·사진을 새 테이블로 옮기는 변경이 아니다. 목록에 연결된 공통 ID를 노출하는 응답 보완이다.

외부 후보의 공통 ID가 아직 없으면 목록 placeId는 null이다. 목록 조회로 ID를 새로 만들지 않으며 kakaoPlaceId로 상세를 요청할 수 있다. 상세의 두 선택자·stationName 조건은 [API 명세](api.md)를 따른다. 목록 placeId 보완은 로컬 구현·테스트 완료, AWS 배포·프론트 반영은 별도다.

## 테이블 범위와 Chen 쪽 구성

| 범위 | 테이블 |
|---|---|
| 지하철 2개 | station_nodes, station_edges |
| 모임 2개 | room, participant |
| 장소·평가 4개 | place_identity, curated_place, curated_place_station, place_rating |
| 제보·심사 4개 | admin, place_submission, place_submission_lookup, place_submission_photo |
| 정기 알림 3개 | submission_notification_job, submission_notification_activation, submission_notification_receipt |
| 잔존 레거시 3개 | place, station_collection, facility_report |

Chen은 ①공통 장소·역 연결 ②모임·참가자 ③제보·심사 ④비교·사진 ⑤익명 별점 ⑥정기 알림 ⑦지하철 그래프 ⑧잔존 레거시 순서다. 밑줄은 PK이며 복합 PK는 각 구성 속성에 밑줄을 표시했다. FK·UNIQUE는 글자로 구분한다. 지하철 쪽의 출발/도착 노드는 같은 테이블의 역할을 두 번 그린 것이다. 레거시 시설 제보의 선택 관리자 FK는 쪽 하단 설명에 표기했다.

## 적용된 제약과 남은 범위

| 변경 | 현재 물리 구조 |
|---|---|
| V10 | admin.role: REVIEWER/OPERATOR/SUPER_ADMIN |
| V11 | place_submission_lookup: 제보별 공공데이터 비교 결과 |
| V12 | room.expected_participant_count CHECK 3~8 |
| V13 | place_identity(id, nullable UNIQUE kakao_place_id), curated_place.place_identity_id NOT NULL UNIQUE FK |
| V14 | curated_place.description, place_submission.submitted_description, place_submission_photo(image_data MEDIUMBLOB) |
| V15 | participant 닉네임 UNIQUE 제거, (room_id,id) 일반 인덱스 |
| V16~V20 | 알림 job·실행권·활성화·receipt·발행 예약. [알림 물리 모델](notification-current-contract.md) |
| V21 | place_rating: (place_identity_id,anonymous_identifier CHAR(36)) 복합 PK, score INT CHECK 1~5, 공통 ID FK RESTRICT |

사진은 submission_id FK RESTRICT, (submission_id,display_order) UNIQUE, 표시순1~5·바이트1~5,000,000 CHECK다. 총 장수·해상도·JPEG 검증은 앱에서도 수행한다. 사진 테이블에 외부 저장소 키는 없다.

place_submission에는 아직 직접 place_identity_id FK가 없다. 승인 결과 resolved_curated_place_id로 자체 장소를 연결한다. facility_report는 제거되지 않았고 기존 curated_place.kakao_place_id도 보존한다. 초기 V13 이전 때 ID를 복사했어도 자체 장소 PK와 공통 ID는 다른 식별자다.

유형은 현재 CAFE. STUDY_CAFE/LIBRARY·conversation_status·제보 공통 ID 직접 FK 등 과거 확장 도식은 미적용이다. 9/23 제품 합의는 기존 다섯 시설 필터이며 유형/대화 가능은 요청 시 재검토한다. [현행 도메인](domain.md)·[시스템 상태](current-system-status.md).

이번 정비에서 미구현 컬럼을 DBML·Chen에서 제거하고, 남아 있는 레거시 테이블과 호환 컬럼을 복원했다. participant 닉네임 UNIQUE는 없고 역 연결은 800m 내 모든 지원 역을 대상으로 한다. 최대3개 제한·역명/노선 UNIQUE·room.status CHECK처럼 실제 DDL에 없는 제약을 추가하지 않았다.

검증은 V1~V21 선언과 도식 파일을 대조하는 정적 검사다. SQL 파일 변경이나 마이그레이션 실행은 없으며 실제 서버의 수동 스키마 변경 여부까지 확인한 것은 아니다. DBML의 보조 인덱스23개는 명시 선언 기준이며 PK·MySQL이 자동 생성하는 FK 지원 인덱스는 이 숫자에서 제외한다. CHECK는52개다.

<details>
<summary>이전 설계·구현·검증 기록 (당시 상태, 현재 계약 아님)</summary>

아래 원문은 변경 경위를 보존한 이력이다. 미구현·다음 작업·현재라는 표현과 테스트 수치는 각각 기록 당시 기준이며 위 현행 계약보다 우선하지 않는다.

# 2026-09-21 현재 모델 안내

> **2026-09-21 AWS 테스트 서버 확인:** 사용자 제공 터미널 결과와 수신 확인에 따라 V19·V20 적용, 알림 테이블 쓰기 권한, RabbitMQ 정상 기동, 실제 Slack Webhook 수신, 알림 플래그 4개 true 및 정상 큐 소비자 1개를 확인했다. 코드의 기본값 false와 서버 설정 true는 구분한다. 최초 활성화 시각은 DB에 보존하는 정책이다. 첫 정기 20시 작업의 생성→소비→완료 기록까지의 전체 검증은 아직 남아 있다. 아래 날짜별 미적용·OFF 기록은 당시 이력이다.

알림은 아래 V20 물리 모델을 따른다. 이후 기존 전체 Mermaid는 목표 확장을 포함한다. place_identity(V13), 사진·설명(V14), 닉네임 중복 허용(V15)은 적용됨. 별점·유형·대화 가능·제보 공통 ID 직접 연결은 아직 목표이며, 전체 목표 도식을 실제 DB 덤프로 사용하지 않는다.

## 알림 물리 모델 — V16~V20

```mermaid
erDiagram
    place_submission ||--o| submission_notification_receipt : "알림 완료 기록"
    submission_notification_job ||--o{ submission_notification_receipt : "전송 대상"
    submission_notification_activation {
        tinyint id PK "CHECK id = 1"
        datetime activated_at "DATETIME(6), NOT NULL"
    }
    submission_notification_job {
        bigint id PK "AUTO_INCREMENT"
        datetime window_start "DATETIME(6), NOT NULL"
        datetime window_end UK "DATETIME(6), NOT NULL"
        varchar status "VARCHAR(20), NOT NULL"
        int attempt_count "NOT NULL DEFAULT 0"
        datetime next_attempt_at "DATETIME(6), nullable"
        varchar execution_token "VARCHAR(36), nullable"
        datetime lease_until "DATETIME(6), nullable"
        datetime publish_not_before "DATETIME(6), nullable"
    }
    submission_notification_receipt {
        bigint submission_id PK,FK
        bigint job_id FK "NOT NULL"
    }
```

- `submission_notification_receipt.submission_id` → `place_submission.id`: 제보 1건에 완료 기록 0..1건. 독립 receipt ID·별도 전송 시각 컬럼은 없다.
- `submission_notification_receipt.job_id` → `submission_notification_job.id`: 작업 하나에 완료 기록 0..N건. 두 FK는 삭제 CASCADE가 없으며 참조 중인 부모 삭제를 막는다.
- activation은 독립 singleton이며 job이나 제보를 향한 FK가 없다. job에도 제보 FK는 없고 receipt가 두 테이블을 연결한다.
- 모든 알림 DATETIME은 마이크로초 정밀도와 한국 로컬 시각을 사용한다. V19는 기존 `place_submission.created_at`도 DATETIME(6)으로 바꾼다.
- 작업 UNIQUE: `window_end`. CHECK: `window_start < window_end`, `attempt_count >= 0`, 허용 상태 6개. 인덱스: `(status, next_attempt_at)`.
- PENDING/RETRY_WAIT는 next_attempt_at 필수. PROCESSING/SUCCEEDED/FAILED/EMPTY는 NULL. PROCESSING에서만 execution_token·lease_until이 모두 필수이며 다른 상태에서는 둘 다 NULL이다.
- 상태: PENDING → PROCESSING → SUCCEEDED / EMPTY / RETRY_WAIT / FAILED. RETRY_WAIT 및 만료 PROCESSING은 기한 내 재획득 가능하다. publish_not_before는 실행권과 별개의 발행 간격 제어다.

Chen에서는 완료 기록을 제보에 종속된 확장 정보(1:0..1)로 표현한다. 물리 PK는 제보 PK를 공유하며, 자체 부분키를 가진 약한 엔티티로 표현하지 않는다. 작업과 완료 기록은 1:N 일반 관계다. singleton 활성화는 독립 엔티티다.

> **2026-09-12 V13 적용:** 공통 장소 식별 테이블·JPA 조회 전환을 원본 DB에 적용하고 실제 검색/추천을 확인했다. 기존 API의 sourceId/curatedPlaceId 의미와 기존 카카오 ID 컬럼은 유지한다. 별점·사진 등 나머지 목표 구조는 아직 미구현이다. [검증 기록](place-identity-jpa-verification-2026-09-12.md).

# ERD — V20 적용 구조와 별도 목표 확장

> **2026-09-12:** 익명 별점 목표 반영. `place_rating`의 장소 ID+익명 식별값 복합 PK로 유일성을 보장하고 재평가는 점수만 수정한다. 평균·평가 수는 조회 집계다. Chen 7쪽에 반영. [세부 설계와 미정 항목](anonymous-rating-design-2026-09-12.md). 실제 DB/JPA V11 미변경.

> **2026-09-11 설계 변경:** 아래 Mermaid/DBML은 place_identity 확장을 포함한 목표 구조다. 실제 DB/JPA는 V11 그대로이며 신규 마이그레이션은 아직 작성·적용하지 않았다. Chen 5쪽은 같은 확장 관계를 표현한다.

*2026-09-10 갱신. V9 제안 NULL 허용과 V10 관리자 역할 반영. 후보 장소 생명주기와 역 직선거리 저장안을 Flyway V5와 JPA 엔티티에 적용했다.*

> **구현 상태:** 2026-09-11 Flyway V11 실제 적용 및 JPA validate/부팅 완료.
> 접수 커밋 → 제한 시간 공공데이터 비교 → 별도 결과 저장 연결 완료. 운영 지역 미설정 시 관리자 확인 대상으로 남긴다. [구현 범위](place-submission-lookup-plan.md).
> 현재 DB에는 V2의 `place`·`station_collection` 캐시 테이블이 아직 남아 있다.
> V2 테이블은 신규 Repository·승인 흐름·조회 코드의 전환과 기존 행 수를 확인한 뒤 후속 마이그레이션에서 제거한다.

같은 모델의 형식:

| 파일 | 표기 | 용도 |
|---|---|---|
| `erd.md` | Mermaid | 관계와 핵심 컬럼을 빠르게 검토 |
| `erd.dbml` | DBML | dbdiagram.io에서 물리 ERD 출력 |
| `erd-chen.drawio` | Chen | 논리 모델과 관계의 의미 검토 |
| `domain.md` | 데이터 사전 | 값·NULL·상태 전이 규칙 |

---

## 1. 논리 모델을 물리 모델로 옮긴 결과

### 2026-09-11 시안 반영 예정 범위

도식은 V11 기반에 공통 장소·통합 제보·사진·익명 평가 목표 설계를 반영한다. [화면 계약](screen-contract-handoff-2026-09-11.md)의 세부 미정 항목과 실제 구현은 구분한다.

- 목표 반영: 익명 평가 저장 구조, 제보 사진 연결 구조, 공개 설명·대화 가능 및 제보값, 장소 유형 확장, 예상 인원 상한 8 제약. 실제 DB 적용은 후속이다.
- 추가하지 않음: 회원·개인 찜 테이블, 참여 방식 컬럼, 화면 정렬/필터 상태, 라이선스 화면 테이블.
- 평균·편차는 계산값, 지도 좌표는 보유/조회 데이터에서 제공한다. 보행 경로 영속 저장 여부는 제공처 확인 전 확정하지 않는다.
- 사진/평가가 외부·자체 장소를 연결하는 방식은 공통 장소 식별 설계가 먼저다. 확정 스냅샷 저장 범위의 코드/API와 설명 불일치는 후속 검토 항목이다.

| 논리 개념 | 물리 표현 | 키 결정 |
|---|---|---|
| 엔티티 `PARTICIPANT` | `participant` | `id` PK, 닉네임 중복 허용 |
| `CURATED_PLACE`—`STATION` M:N | `curated_place_station` | `(curated_place_id, station_name)` 복합 PK + 관계의 직선거리, 별도 `id` 없음 |
| 익명 신규 장소 제안 | `place_submission` | 독립 `id` PK, 승인 시 해결된 `curated_place_id` 연결 |
| 장소당 여러 시설 제보 | `facility_report` | 독립 `id` PK + `curated_place_id` FK |
| 관리자 최종 심사 0..1회 | `place_submission.reviewed_by_admin_id`, `facility_report.reviewed_by_admin_id` | 승인 전 NULL인 `admin.id` FK. `review_action` 테이블 없음 |
| 확정장소 | `room.confirmed_place_*` | FK가 아닌 스냅샷 |
| Kakao 실시간 후보 | 테이블 없음 | 요청 메모리에서만 사용하고 응답 후 폐기 |

`station_name`은 논리적으로 STATION을 가리키지만, 659개 역은 `StationIndex`가 메모리에서 만드는
그룹이므로 참조할 물리 테이블이 없다. `participant.station_name`, `room.confirmed_station`,
`curated_place_station.station_name`은 같은 `VARCHAR(50)` 도메인을 사용하지만 FK는 아니다.

---

## 2. Mermaid ERD

통합 제보·사진 목표 확장 포함. facility_report는 실제 DB에는 남아 있지만 목표 도식에서는 제거했다. [설계 및 이전 조건](submission-photo-design-2026-09-11.md).

```mermaid
erDiagram
    place_identity ||--o{ place_rating : "has anonymous ratings"
    place_rating {
        bigint place_identity_id PK,FK
        char anonymous_identifier PK "UUID CHAR(36), Expo generated"
        int score "CHECK 1 to 5, integer only"
    }
    place_identity ||--o{ place_submission : "receives"
    place_submission ||--o{ place_submission_photo : "0 to 5 photos"
    place_submission_photo {
        bigint id PK
        bigint submission_id FK
        mediumblob image_data "V14 JPEG DB 저장"
        int display_order "1..5 unique per submission"
    }
    place_identity ||--o| curated_place : "has curated information"
    place_identity {
        bigint id PK
        varchar kakao_place_id UK "nullable"
    }
    place_submission ||--o| place_submission_lookup : "lookup"
    place_submission_lookup {
        bigint submission_id PK,FK
        varchar lookup_status
        varchar public_place_id
        varchar matched_name
        varchar matched_road_address
        decimal latitude
        decimal longitude
        char data_reference_month
        datetime created_at
        datetime updated_at
    }
    room ||--o{ participant : "contains"
    curated_place ||--o{ curated_place_station : "shown near"
    curated_place o|--o{ place_submission : "resolves"
    admin o|--o{ place_submission : "reviews"
    station_nodes ||--o{ station_edges : "from"
    station_nodes ||--o{ station_edges : "to"

    room {
        bigint id PK
        varchar code UK
        varchar title
        int expected_participant_count
        datetime scheduled_at
        char host_token
        varchar status
        varchar confirmed_station
        varchar confirmed_place_source
        varchar confirmed_place_source_id
        varchar confirmed_place_name
        varchar confirmed_place_url
        varchar confirmed_place_address
        decimal confirmed_place_latitude
        decimal confirmed_place_longitude
        datetime confirmed_at
        datetime created_at
        datetime expires_at
    }

    participant {
        bigint id PK
        bigint room_id FK
        varchar nickname
        varchar station_name
        datetime created_at
    }

    curated_place {
        varchar conversation_status "UNKNOWN AVAILABLE UNAVAILABLE"
        text description "nullable"
        bigint id PK
        bigint place_identity_id FK,UK
        varchar name
        varchar road_address
        varchar place_type
        varchar visibility_status
        varchar kakao_place_url
        decimal latitude
        decimal longitude
        varchar power_level
        varchar seat_level
        varchar wifi_status
        varchar reservation_status
        varchar size_level
        varchar basic_source_type
        varchar basic_source_reference
        datetime basic_checked_at
        datetime created_at
        datetime updated_at
    }

    curated_place_station {
        bigint curated_place_id PK,FK
        varchar station_name PK
        int straight_line_distance_meters
    }

    place_submission {
        varchar submitted_place_type "nullable CAFE STUDY_CAFE LIBRARY"
        varchar conversation_status "nullable AVAILABLE UNAVAILABLE"
        bigint place_identity_id FK
        text submitted_description "nullable"
        bigint id PK
        varchar submitted_name
        varchar submitted_road_address
        varchar submitted_kakao_place_id
        varchar submitted_kakao_place_url
        decimal submitted_latitude
        decimal submitted_longitude
        varchar power_level
        varchar seat_level
        varchar wifi_status
        varchar reservation_status
        varchar size_level
        varchar submitter_type
        varchar source_type
        varchar submission_status
        datetime observed_at
        varchar evidence_reference
        varchar note
        bigint resolved_curated_place_id FK
        bigint reviewed_by_admin_id FK
        datetime reviewed_at
        varchar rejection_reason
        datetime created_at
    }


    admin {
        bigint id PK
        varchar login_id UK
        varchar password_hash
        varchar display_name
        varchar role "REVIEWER / OPERATOR / SUPER_ADMIN"
        varchar admin_status
        datetime created_at
        datetime updated_at
    }

    station_nodes {
        int id PK
        varchar station_name
        varchar line_no
        varchar station_code
        char timetable_code
        decimal latitude
        decimal longitude
        boolean is_supported
    }

    station_edges {
        bigint id PK
        int from_node_id FK
        int to_node_id FK
        int seconds
        varchar edge_type
        varchar source
    }
```

---

## 3. 테이블별 책임

### `room`

2026-09-12 합의: 목표 DBML의 예상 인원 CHECK를 BETWEEN 3 AND 8로 변경했다. 실제 DB는 여전히 하한만 적용돼 있으며 후속 마이그레이션이 필요하다. 실제 참가자 수는 방 단위 동시성 제어와 서버 검증으로 보장하고 별도 카운터 컬럼은 추가하지 않는다.

2026-09-11 화면 계약: 예상 인원은 3~8명이며 실제 참가자도 최대 8명이다. 현행 DB CHECK는 예상 인원 하한 3만 검사한다. 상한 마이그레이션은 아직 적용하지 않았으며 이 문서는 현행 물리 구조를 유지한다. 참가자 수 상한은 여러 행에 걸치므로 참가자 추가의 동시성 제어도 필요하다. 참여 방식과 저장 전 임시 입력을 위한 컬럼은 추가하지 않는다.

모임의 수명과 확정 결과를 가진다. 확정 장소는 CURATED와 KAKAO_LIVE 중 어느 쪽도 될 수 있으므로
특정 장소 테이블을 FK로 참조하지 않는다.

- `confirmed_place_source`: `CURATED` / `KAKAO_LIVE`
- `confirmed_place_source_id`: 서로 다른 ID 형식을 담는 `VARCHAR(64)`
- CURATED는 이름·주소·좌표까지 스냅샷으로 보존할 수 있다.
- KAKAO_LIVE는 운영 전 재확인한 저장 허용 범위에 맞춰 장소 ID·랜딩 URL만 남긴다.
- 모든 `confirmed_*`가 NULL이면 아직 확정되지 않은 상태다.

### `participant`

참가자는 `id BIGINT AUTO_INCREMENT`로 식별한다. 닉네임·출발역은 중복 가능하다. V15는 닉네임 UNIQUE를 제거하고 `(room_id, id)` 조회 인덱스를 둔다. `room_id` FK의 `ON DELETE CASCADE`는 유지한다.

### `curated_place`

목표 구조: place_type 허용값은 CAFE/STUDY_CAFE/LIBRARY로 확장한다. conversation_status는 UNKNOWN/AVAILABLE/UNAVAILABLE이며 기본 UNKNOWN이다. 제보에는 nullable submitted_place_type과 conversation_status를 추가하고 제출값만 승인 반영한다. 유형은 시설 개수에 포함하지 않으며 대화 가능/불가 하나만 제출해도 시설 최소 1개를 충족한다. DB/JPA 미적용이며 신규 장소 승인 시 유효한 유형 확보가 필요하다.

목표 설계에서는 NOT NULL UNIQUE place_identity_id로 공통 장소를 참조한다. 공통 장소 하나에는 자체 장소가 0개 또는 1개이며, 자체 장소는 반드시 공통 장소 하나에 속한다. 기존 kakao_place_id는 place_identity로 이전하여 같은 값을 양쪽에서 관리하지 않는다. 실제 이전은 후속 마이그레이션과 코드 변경을 함께 수행한다.

서비스가 직접 관리하는 장소 마스터이자 승인된 시설 현재값이다. Kakao 전체 응답 캐시가 아니다.

- `kakao_place_url`은 선택적 연결값이다. 카카오 ID는 목표 구조의 `place_identity.kakao_place_id`에서 NULL 허용 UNIQUE로 관리한다.
- 시설 현재값 다섯 개는 `NOT NULL DEFAULT 'UNKNOWN'`이다.
- `visibility_status`로 폐업·재검토 대상을 hard delete하지 않고 숨긴다.
- 기본정보 출처와 확인일은 시설 제보 이력과 별도로 둔다.

### `curated_place_station`

자체 장소가 어느 역의 추천 결과에 나타나는지 나타내는 교차 테이블이다.

- PK: `(curated_place_id, station_name)`
- `curated_place_id`만 FK다. 삭제 시 연결행은 CASCADE한다.
- `straight_line_distance_meters`는 장소 좌표와 역 중심점으로 계산한 Haversine 직선거리다. 도보거리나 도보시간이 아니다.
- 논리 Chen 모델에서는 `위치` 관계의 유도 속성이지만, 거리순 조회를 위해 물리 DB에 저장한다.
- 좌표가 있는 장소는 가까운 지원 역 최대 3개와 연결하고, 1km 밖이라는 이유로 장소를 삭제하지 않는다.
- 조회는 역 기준이므로 `(station_name, straight_line_distance_meters, curated_place_id)` 보조 인덱스가 필요하다.
- 별도 `id`는 관계 자체에 독립 수명이나 참조자가 없으므로 만들지 않는다.

### `facility_report` — 현행 V11, 통합 이전 후 제거 예정

익명 사용자·GDG·관리자 조사와 자동 수집 GitHub·블로그 근거에서 들어온 시설 수정 제보 원본이다. 한 장소에 여러 제보가 생기므로
`curated_place_id`를 PK로 쓸 수 없고 독립 `id`가 필요하다.

- 제보 시설값은 부분 입력을 허용한다. 여기서 NULL은 **미확인**이 아니라 **이 제보가 답하지 않음**이다.
- `submitter_type`은 입력 경로, `source_type`은 자동 수집의 원출처다. 둘을 한 enum에 섞지 않는다.
- `SYSTEM` 제보는 `source_type`과 `evidence_reference`가 필수다. 직접 제보는 `source_type`이 NULL일 수 있다.
- 별도 `collected_at`은 두지 않는다. 실제 관찰일은 `observed_at`, DB 등록일은 `created_at`이 담당한다.
- 저장소명·라이선스·커밋을 별도 컬럼으로 반복하지 않는다. 라이선스는 프로젝트 문서, 커밋은 고정 근거 URL로 보존한다.
- 다섯 시설값 중 최소 하나는 NOT NULL이어야 한다.
- 승인 시 입력된 값만 `curated_place` 현재값에 병합한다. NULL로 기존 값을 덮지 않는다.
- `reviewed_by_admin_id`와 `reviewed_at`은 PENDING 동안 NULL이다.
- REJECTED일 때 `rejection_reason`을 기록하고 장소 현재값은 바꾸지 않는다.
- 관리자 대기 목록용 `(report_status, created_at)` 인덱스를 둔다.

### `place_submission`

DB에 없는 새 카페와 그 시설정보를 익명으로 제안하는 승인 전 원본이다.

- 익명 제출자는 계정 FK 없이 `submitter_type = ANONYMOUS`로 기록한다.
- V9부터 상호·도로명주소는 NULL 허용. 공개 제안은 카카오 ID·링크와 시설 최소 1개만 저장하고 이름·주소·좌표는 저장하지 않는다.
- `SYSTEM` 제출은 `source_type`과 고정 근거 URL이 필수다.
- 승인 시 새 `curated_place`를 만들거나 기존 중복 장소와 병합하고 `resolved_curated_place_id`를 남긴다.
- 반려된 행도 삭제하지 않아 중복 제안과 관리자 판단을 보존한다.
- 제안 원본, 장소 생성·병합, 시설 현재값 반영, 상태 변경은 하나의 승인 트랜잭션으로 다룬다.

### `admin`

일반 사용자와 분리된 운영 계정이다. 공개 가입은 없다. role 기본값은 REVIEWER이며 OPERATOR/SUPER_ADMIN도 허용한다. status는 활성 여부, role은 허용 업무다.

팀 역할 매핑: 백엔드(사용자) = SUPER_ADMIN, 프론트 = OPERATOR, 디자이너 = REVIEWER.
세 등급 모두 승인·반려할 수 있고, 등급 차이는 운영·계정 관리 권한에 적용한다.

- `login_id`는 UNIQUE다.
- 권한 있는 관리자 한 명의 승인 또는 반려로 최종 처리한다. 2인 결재나 담당자 선점 속성은 두지 않는다.
- 승인·반려 API 구현 시 PENDING에서 한 번만 최종 상태로 바뀌도록 트랜잭션에서 보장한다. 동시 검토 자체를 막는 정책은 아니다.
- 비밀번호 원문은 저장하지 않고 `password_hash`만 저장한다.
- 삭제 대신 `admin_status = 'DISABLED'`로 비활성화해 과거 심사 FK를 보존한다.

---

## 4. 상태와 CHECK 제약

MySQL 컬럼은 확장 가능한 `VARCHAR`로 두되 DB CHECK와 애플리케이션 enum을 같은 값으로 유지한다.

| 컬럼 | 허용값 |
|---|---|
| `room.status` | `OPEN`, `CONFIRMED` |
| `room.confirmed_place_source` | `CURATED`, `KAKAO_LIVE`, NULL |
| `curated_place.visibility_status` | `ACTIVE`, `REVIEW_REQUIRED`, `HIDDEN` |
| `curated_place.place_type` | `CAFE` |
| `curated_place.basic_source_type` | `DIRECT`, `OFFICIAL`, `GITHUB`, `PUBLIC_DATA`, `USER_SUBMISSION`, `OTHER` |
| `place_submission.submitter_type`, `facility_report.submitter_type` | `ANONYMOUS`, `GDG`, `ADMIN`, `SYSTEM` |
| `place_submission.submission_status` | `PENDING`, `APPROVED`, `REJECTED` |
| `place_submission.source_type`, `facility_report.source_type` | `GITHUB`, `BLOG`, `OTHER`, NULL |
| `facility_report.report_status` | `PENDING`, `APPROVED`, `REJECTED` |
| `admin.admin_status` | `ACTIVE`, `DISABLED` |
| `admin.role` | `REVIEWER`, `OPERATOR`, `SUPER_ADMIN` (NOT NULL, 기본 `REVIEWER`, `chk_admin_role`) |
| `curated_place.power_level` | `UNKNOWN`, `NONE`, `FEW`, `MANY` |
| `curated_place.seat_level` | `UNKNOWN`, `FEW`, `MEDIUM`, `MANY` |
| `curated_place.wifi_status`, `reservation_status` | `UNKNOWN`, `AVAILABLE`, `UNAVAILABLE` |
| `curated_place.size_level` | `UNKNOWN`, `SMALL`, `MEDIUM`, `LARGE` |
| `curated_place_station.straight_line_distance_meters` | 0 이상의 정수 미터 |
| `place_submission.power_level`, `facility_report.power_level` | `NONE`, `FEW`, `MANY`, NULL |
| `place_submission.seat_level`, `facility_report.seat_level` | `FEW`, `MEDIUM`, `MANY`, NULL |
| 두 테이블의 `wifi_status`, `reservation_status` | `AVAILABLE`, `UNAVAILABLE`, NULL |
| 두 테이블의 `size_level` | `SMALL`, `MEDIUM`, `LARGE`, NULL |

`place_submission`과 `facility_report`의 부분 입력 컬럼에는 `UNKNOWN`을 넣지 않고 NULL을 사용한다. `UNKNOWN`은 승인된
현재값이 아직 없다는 의미이고, NULL은 특정 제보가 그 항목을 답하지 않았다는 의미라 서로 다르다.

---

## 5. 인덱스와 외래키

| 테이블 | 키/인덱스 | 이유 |
|---|---|---|
| `room` | `UNIQUE(code)`, `INDEX(expires_at)` | 초대 링크 식별, 만료 방 정리 |
| `participant` | `INDEX(room_id, id)` | 모임별 조회·참가자 ID 순 정렬 (V15) |
| `place_identity` | `UNIQUE(kakao_place_id)` | 선택적 외부 ID 유일성 |
| `curated_place` | `UNIQUE(place_identity_id)`, `INDEX(visibility_status)` | 공통 식별자와 일대일 연결, 노출 장소 조회 |
| `curated_place_station` | `PK(curated_place_id, station_name)` | 관계 중복 차단 |
| `curated_place_station` | `INDEX(station_name, straight_line_distance_meters, curated_place_id)` | 역 기준 거리순 장소 조회 |
| `place_submission` | `INDEX(submission_status, created_at)` | 관리자 신규 장소 대기 목록 |
| `place_submission` | `INDEX(submitted_kakao_place_id, submission_status)` | 같은 Kakao 장소 ID 제안 중복 검토 |
| `facility_report` | `INDEX(curated_place_id, created_at)` | 장소별 제보 이력 |
| `facility_report` | `INDEX(report_status, created_at)` | 관리자 승인 대기 목록 |
| `admin` | `UNIQUE(login_id)` | 관리자 로그인 식별 |

외래키 삭제 정책:

- `participant.room_id → room.id`: `ON DELETE CASCADE`
- `curated_place_station.curated_place_id → curated_place.id`: `ON DELETE CASCADE`
- `place_submission.resolved_curated_place_id → curated_place.id`: `ON DELETE RESTRICT` — 승인 결과 추적
- `place_submission.reviewed_by_admin_id → admin.id`: `ON DELETE RESTRICT` — 심사자 보존
- `facility_report.curated_place_id → curated_place.id`: `ON DELETE RESTRICT` — 제보 이력 보존
- `facility_report.reviewed_by_admin_id → admin.id`: `ON DELETE RESTRICT` — 심사자 보존
- `station_edges.from_node_id/to_node_id → station_nodes.id`: 기존 V1 유지

---

## 6. 적용 결과와 후속 마이그레이션 범위

다음 중 1~3과 5는 적용을 마쳤고, 4의 레거시 제거만 후속 마이그레이션으로 남아 있다.

1. `admin`, `curated_place`, `curated_place_station`, `place_submission`, `facility_report` 생성 ✅
2. `room`의 Kakao 전용 확정 컬럼을 출처 공통 스냅샷 컬럼으로 확장 ✅
3. 정규화된 GitHub 후보 39곳을 V6에서 `place_submission(PENDING)`으로 적재 ✅
4. 신규 Repository·승인 흐름·조회 코드 전환과 행 수 확인 뒤 V2의 `place`, `station_collection`과 대응 엔티티 제거
5. V5 JPA 엔티티 `ddl-auto: validate`와 부팅 검증 ✅

이미 적용된 V2~V6 파일은 수정하지 않는다.


## V8~V10 현재 상태

- V8: 기존 7곳 좌표 보완, 전체 좌표 37/39곳·역 연결 86건.
- V9: place_submission 이름/주소 NULL 허용. 기존 시드 원문 유지.
- V10: admin.role NOT NULL·기본 REVIEWER·세 값 CHECK. 기존 DISABLED 유지.
- 세션과 5회 실패/15분 잠금은 서버 메모리이며 별도 테이블·컬럼 없음.
- [역할/API 권한 및 RLS 판단](admin-security-review-2026-09-10.md). 반려 API는 구현됐으며 승인 API는 아직 미구현.

</details>
