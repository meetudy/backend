# 도메인 — 2026-09-23 현행

[물리 구조](erd.md)는 소스 V22 기준이며 AWS 확인은 V21까지다. 알림 완료 기록은 제보의 nullable notification_job_id에 저장한다. 목표 설계와 실행 상태를 혼동하지 않도록 현재 용어·규칙을 먼저 정리한다.

| 도메인 | 의미·현재 제약 |
|---|---|
| 모임(room) | 코드로 공유하는 입력 묶음. 예상3~8명, 실제최대8명. 확정 컬럼은 호환용이며 확정 API 없음 |
| 참가자(participant) | id로 식별. 닉네임·역 중복 허용. 로그인 사용자와 일대일 아님 |
| 공통 장소(place_identity) | 자체/외부 장소를 연결하는 ID. nullable UNIQUE 카카오 ID. 이름·좌표 저장소 아님 |
| 자체 장소(curated_place) | 승인 기본정보·시설·설명. 공통 ID에 NOT NULL UNIQUE FK로 연결, ACTIVE만 공개 |
| 장소 제보(place_submission) | 사용자 시설·설명·사진과 원본 근거. PENDING→APPROVED 또는 REJECTED 한 번 처리 |
| 비교 결과(place_submission_lookup) | 접수 이후 요청 안에서 수행하는 공공데이터 비교. 사용자 입력·관리자 확인값과 구분 |
| 사진(place_submission_photo) | JPEG MEDIUMBLOB. 승인 제보이면서 자체 장소 ACTIVE일 때 공개 |
| 익명 별점(place_rating) | 공통 ID+익명 UUID당 현재 정수점수1~5 하나. 회원·방문 이력 아님 |
| 관리자(admin) | 세션 인증, 활성 상태와 현재 역할로 기능 권한 검사. 모든 역할이 검수 가능 |
| 알림 작업/완료 기록 | 정기 전송 상태와 제보별 통지 완료를 보존. Slack 게시 정확히 한 번 보장은 없음 |

## 식별·공개·승인

목록은 공통 placeId를 함께 반환하며 CURATED sourceId는 자체 장소 행 ID로 유지한다. 상세·별점 placeId는 공통 ID다. 둘은 동일 숫자라고 가정하지 않는다. 읽기만으로 공통 ID를 만들지 않고 외부 별점 저장 때 필요하면 점수와 함께 원자적으로 발급한다. 제보는 아직 공통 ID 직접 입력을 받지 않는다.

카카오 ID는 외부 장소를 대응시키는 nullable UNIQUE 값이며 외부 DB에 걸린 FK가 아니다. 실제 FK는 curated_place.place_identity_id → place_identity.id다. 목록 placeId 추가는 이 연결을 응답에 드러내는 변경이며 기존 PK나 DB 구조를 바꾸지 않는다. [현행 DBML](erd.dbml)과 [Chen 전체 도식](erd-chen.drawio)은 이 구분을 반영한다.

자체 시설의 UNKNOWN은 모름, 제보 null은 미입력이다. NONE/UNAVAILABLE은 확인된 부정값이며 미입력과 다르다. 승인 시 제출된 시설만 갱신하고 설명 미입력은 기존값 유지다. 사진은 승인순 누적, 첫 사진이 대표다. 기본정보는 승인 요청의 선택 본문으로 직접 확인값을 보완할 수 있고 자동 비교 원본은 보존한다.

별점 UUID는 동일인 인증이 아니다. UUID 변경/기기 초기화 후 새 평가가 가능하다. 평균·수는 조회 시 AVG/COUNT, 평균 소수 첫째 자리, 평가 없음은 null/0이다.

## 시간·외부 데이터·범위

일반 DATETIME과 알림/제보 접수의 DATETIME(6)을 구분한다. V19 이후 알림 시각과 place_submission.created_at은 마이크로초 정밀도이며 알림 일정은 Asia/Seoul 20시다. [알림 계약](notification-current-contract.md).

역 주변 카카오 검색은 로컬 최신 코드에서 완료 후1분 메모리 캐시를 사용한다. 자체 DB에 이름·주소·좌표를 카카오 검색값으로 축적하지 않는다. 제보 comparison의 요청 내 처리와 도보 응답 비저장은 유지한다. [정책 경계](kakao-nearby-cache-2026-09-23.md).

확정·재확정/서버 공유/회원/찜 API는 없다. 장소 유형은 CAFE이며 기존 다섯 시설 필터를 사용한다. 공통 ID 직접 제보·주소/GPS 보조는 후속이다. V23은 미사용 place/station_collection/facility_report와 파생 curated_place_station을 제거한다. 자체 주변 검색은 현재 ACTIVE 장소·좌표를 읽어 800m 이내를 계산하며 공통 ID와 공개 API 계약은 유지한다. AWS·로컬 상태는 [현재 현황](current-system-status.md)에서 별도로 확인한다.

<details>
<summary>이전 설계·구현·검증 기록 (당시 상태, 현재 계약 아님)</summary>

아래 원문은 변경 경위를 보존한 이력이다. 미구현·다음 작업·현재라는 표현과 테스트 수치는 각각 기록 당시 기준이며 위 현행 계약보다 우선하지 않는다.

# 현재 적용 상태 — 2026-09-21

AWS 테스트 서버는 V20까지 적용했다. 공통 식별 V13, 사진·설명 V14, 닉네임 중복 허용 V15, 알림 V16~V20을 반영한다. 아래 V11 미구현 설명은 당시 목표 기록이다. 익명 별점·유형/대화 가능 확장·공통 ID 직접 제보는 여전히 후속이다.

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

# 도메인 정의서

> 최종 수정: 2026-09-11
> 상태: **V11 적용·요청 내 공공데이터 비교 연결 완료. 승인·시설 수정·사진·별점 확장은 미구현.**
> 최신 검증 범위: [개발 진행 보고서](development-status-2026-09-11.md). 제품 계약: [화면 계약 인수인계](screen-contract-handoff-2026-09-11.md).
> 물리 구조는 [`erd.md`](./erd.md), 기계 판독용 정의는 [`erd.dbml`](./erd.dbml)을 기준으로 한다.

---

## 1. 도메인 경계

장소 유형·대화 가능 확장 합의: 새 테이블 없이 curated_place.place_type은 CAFE/STUDY_CAFE/LIBRARY로 확장하고 conversation_status(기본 UNKNOWN)를 추가한다. place_submission에는 submitted_place_type과 conversation_status를 nullable로 추가한다. 승인 시 미입력은 유지하고 제출값만 반영한다. 대화 가능/불가도 시설 최소 하나를 충족한다. DB/Java enum·API 구현은 후속이다.

최신 목표 설계: 신규·기존 장소 제보는 place_submission으로 통합한다. place_identity_id로 대상 연결, 사진은 place_submission_photo에 제보당 0~5개 저장한다. 시설은 부분 갱신, 설명은 제출 시 교체/미입력 유지, 승인 사진은 승인순 누적이며 첫 사진이 대표다. facility_report 이전·제거는 DB 조사 후 수행한다. [통합 설계](submission-photo-design-2026-09-11.md). 실제 DB는 V11이다.

공통 장소 식별 확장 설계(2026-09-11): place_identity(id, nullable UNIQUE kakao_place_id)를 추가하고 curated_place가 NOT NULL UNIQUE FK로 참조한다. 자체 장소는 공통 식별자 하나에 속하고 공통 식별자에는 자체 장소가 0..1개다. 기존 자체 장소의 카카오 ID는 공통 식별자로 이전하는 목표이며 DB/JPA 미적용이다. [첫 설계 단위](place-identity-design-2026-09-11.md) 참조.

2026-09-11 목표 확장: 개인 찜은 프론트 기기 내 저장이며 회원/찜 도메인 테이블을 만들지 않는다. 익명 별점은 포함하되 평가 식별·저장 구조는 후속 설계한다. 제보는 장소 선택·시설 하나 필수, 사진 최대 5장과 설명 선택이며 제보 단위 승인 후 공개한다. 대기/반려된 수정 제보는 기존 공개값을 변경하지 않는다. 사진·대화 가능·공개 설명은 현행 필드로 구현 완료된 기능이 아니다. 지도와 라이선스 화면은 프론트 표시 역할이며, 상세 좌표·보행 경로 데이터 제공은 백엔드 계약을 따른다.

이 서비스는 크게 세 영역으로 나뉜다.

| 영역 | 책임 | 주요 데이터 |
|---|---|---|
| 지하철 | 출발역 간 이동 비용 계산 | `station_nodes`, `station_edges`, 메모리의 `STATION` |
| 모임 | 참가자 입력, 중간역·장소 확정 | `room`, `participant` |
| 장소 시설 | 익명 신규 장소 제안, 자체 장소와 시설 제보의 검수 | `place_submission`, `curated_place`, `curated_place_station`, `facility_report`, `admin` |

Kakao Local API 결과는 장소 탐색 시 실시간으로 섞어 보여주지만, 자체 장소 데이터로 영구 저장하지 않는다. 자체 DB에는 직접 수집하거나 제보받아 검수한 데이터만 둔다.

---

## 2. 핵심 용어

### 2-1. 지하철

| 용어 | 정의 |
|---|---|
| 노드(`station_node`) | 하나의 `(역, 노선)` 조합. 예: `강남:2호선`, `강남:신분당선`은 서로 다른 노드다. |
| 역(`STATION`) | 환승 간선으로 연결된 노드의 묶음. 별도 테이블이 아니라 애플리케이션 부팅 시 메모리에서 구성한다. |
| 일반 간선 | 같은 노선에서 인접한 두 노드를 잇는 이동 구간이다. |
| 환승 간선 | 같은 실제 역의 다른 노선 노드를 잇는 `line = 'TRANSFER'` 구간이다. |
| 실제 시간(`seconds`) | 원본 이동시간이다. 사용자에게 보여주는 시간의 기준이다. |
| 계산 비용(`cost`) | 환승 배수·고정분을 반영한 경로 선택용 값이다. 실제 시간과 다를 수 있다. |
| 중간역 | 참가자 중 가장 오래 걸리는 사람의 비용을 최소화하는 역이다. 현재 기준은 minimax다. |

같은 역을 이름만으로 묶지 않는다. 동명이역의 순간이동을 막기 위해 `TRANSFER` 간선 연결 여부로 같은 역을 판단한다.

### 2-2. 모임

| 용어 | 정의 |
|---|---|
| 방(`room`) | 공유 링크 하나에 대응하는 모임 단위다. |
| 초대 코드(`code`) | 참가자가 방에 들어갈 때 쓰는 추측 불가능한 공개 식별자다. |
| 방장 토큰(`host_token`) | 일정 수정·재확정처럼 방장 전용 변경을 허가하는 비밀값이다. |
| 참가자(`participant`) | 방 안의 닉네임과 출발역 한 쌍이다. 로그인 사용자와 동일한 개념이 아니다. |
| 예상 인원 | 3~8명 범위의 예상 규모다. 대리 입력에서는 닉네임 칸 수로 정한다. 예상 인원 초과 참여는 실제 총 8명 이내에서 허용한다. |
| 확정 스냅샷 | 확정 당시 중간역 또는 장소의 이름·주소·좌표 등을 방에 복사해 보존한 값이다. |

### 2-3. 장소 시설

| 용어 | 정의 |
|---|---|
| 자체 장소(`curated_place`) | 서비스가 직접 확보하고 관리하는 장소다. 화면에 쓸 현재 승인 시설값을 가진다. |
| 신규 장소 제안(`place_submission`) | 익명 사용자·GDG·관리자·자동 수집기가 제출한 승인 전 카페 기본정보와 부분 시설값의 스냅샷이다. |
| Kakao 실시간 장소(`KAKAO_LIVE`) | 요청 시 Kakao Local API에서 받아 화면에 섞는 장소다. 자체 장소 원본으로 저장하지 않는다. |
| 브랜드 시설 힌트 | 공식 브랜드 안내를 근거로 응답 시 계산한 `LIKELY_AVAILABLE` 또는 `UNKNOWN`이다. 지점별 승인 시설값이 아니며 DB에 저장하지 않는다. |
| 시설 제보(`facility_report`) | 이미 승인된 장소에 대해 익명 사용자·GDG·관리자 또는 자동 수집기가 제출한 시설 수정 원자료다. |
| 제출 주체(`submitter_type`) | 어느 입력 경로에서 제출됐는지 나타낸다. 익명 사용자는 계정 FK 없이 `ANONYMOUS`, 자동 수집은 `SYSTEM`이다. |
| 외부 출처 유형(`source_type`) | 자동 수집 제보의 원출처가 GitHub인지 블로그인지 나타낸다. 직접 제보에는 NULL을 허용한다. |
| 현재 시설값 | 승인된 제보가 반영된 `curated_place`의 콘센트·좌석·와이파이·예약·규모 값이다. |
| 관리자(`admin`) | 신규 장소 제안과 시설 제보를 승인 또는 반려할 수 있는 운영 계정이다. 익명 제출자는 계정을 만들지 않는다. |
| 근거(`evidence_reference`) | 공식 페이지, 공개 저장소, 현장 확인 메모 등 판단을 다시 확인할 수 있는 참조다. 리뷰 문장 원문 저장을 뜻하지 않는다. |
| 노출 상태(`visibility`) | 장소 자체를 추천 결과에 보여줄지 결정한다. 제보의 검수 상태와는 별개다. |

장소 크기만으로 콘센트·와이파이를 자동 확정하지 않는다. 크기는 제보 후보를 고르는 보조 신호가 될 수 있지만, 시설 사실의 근거는 아니다.

---

## 3. 공통 데이터 도메인

| 데이터 | 물리 타입 | 적용 위치 | 규칙 |
|---|---|---|---|
| 역 이름 | `VARCHAR(50)` | 노드, 참가자, 확정역, 장소-역 연결 | 메모리 `STATION`의 표시 이름과 일치해야 한다. |
| 노선 이름 | `VARCHAR(30)` | 노드, 간선 | 환승 간선은 `TRANSFER`를 사용한다. |
| 방 코드 | `VARCHAR(16)` | `room.code` | 전역 유일, `SecureRandom` 기반 생성 대상이다. |
| 방장 토큰 | `CHAR(36)` | `room.host_token` | 방 코드와 함께 권한을 확인하며, 외부에 공개하지 않는다. |
| 닉네임 | `VARCHAR(30)` | `participant.nickname` | 중복 가능한 표시 이름이며 참가자는 id로 식별한다. |
| 장소명 | `VARCHAR(100)` | 신규 장소 제안, 자체 장소, 확정 장소 | 사용자가 식별할 수 있는 표시 이름이다. |
| 주소 | `VARCHAR(200)` | 신규 장소 제안, 자체 장소, 확정 장소 | V9부터 신규 제안은 도로명주소 NULL 허용; 공개 Kakao 제안은 이름/주소/좌표 비저장, 승인된 자체 장소는 공공 원본 사정에 따라 NULL을 허용한다. |
| URL | `VARCHAR(200)` | 자체 장소, 확정 장소 | Kakao 상세 링크 등 출처 페이지다. |
| Kakao 장소 ID | `VARCHAR(32)` | `curated_place.kakao_place_id` | 연결된 장소에만 존재하며, 존재할 때 유일하다. |
| 외부 원본 ID | `VARCHAR(64)` | `room.confirmed_place_source_id` | 확정 장소의 출처별 ID를 담는 범용 스냅샷 필드다. |
| 위도·경도 | `DECIMAL(10,7)` | 신규 장소 제안, 자체 장소, 확정 장소 | 위도와 경도는 둘 다 있거나 둘 다 없어야 한다. |
| 근거 참조 | `VARCHAR(500)` | 신규 장소 제안, 시설 제보 | GitHub 커밋 고정 URL·블로그 URL 또는 짧은 출처 설명이다. 원문 리뷰 보관용이 아니다. |
| 날짜·시각 | `DATETIME` | 생성·수정·관찰·검수 시각 | 현재 애플리케이션 기준 시간대를 사용하며, 정책 변경 전까지 오프셋은 별도 저장하지 않는다. |
| 지하철 원본 ID | `INT` | 노드·간선 | ETL 산출물의 범위를 그대로 따른다. |
| 서비스 ID | `BIGINT` | 방·참가자·신규 장소 제안·장소·시설 제보·관리자 | DB 자동 증가값을 사용한다. |

---

## 4. 상태값 정의

DB에서는 배포 순서를 단순하게 유지하기 위해 `VARCHAR`로 저장하고, 애플리케이션 enum과 검증으로 허용값을 제한한다. 추후 DB `CHECK` 제약을 도입한다면 아래 값과 동일해야 한다.

### 4-1. 모임과 확정 장소

| 필드 | 허용값 | 의미 |
|---|---|---|
| `room.status` | `OPEN` | 참가자 입력 및 추천 전 상태 |
|  | `CONFIRMED` | 중간역 또는 장소가 확정된 상태 |
| `confirmed_place_source` | `CURATED` | 자체 장소를 확정함 |
|  | `KAKAO_LIVE` | Kakao 실시간 결과를 확정함 |

### 4-2. 자체 장소

| 필드 | 허용값 | 의미 |
|---|---|---|
| `place_type` | `CAFE` | MVP에서 다루는 일반 카페 |
| `visibility_status` | `ACTIVE` | 추천 결과에 노출 가능 |
|  | `REVIEW_REQUIRED` | 폐업 의심·정보 노후화 등으로 재검토 필요 |
|  | `HIDDEN` | 폐업 확인 또는 운영 판단으로 비노출 |
| `basic_source_type` | `DIRECT` | 운영팀의 현장 확인·직접 입력 |
|  | `OFFICIAL` | 매장 공식 페이지·공식 안내 |
|  | `GITHUB` | 공개 저장소의 정리 자료 |
|  | `PUBLIC_DATA` | 공공데이터 자료 |
|  | `USER_SUBMISSION` | 관리자 승인을 통과한 사용자 신규 장소 제안 |
|  | `OTHER` | 위 분류에 속하지 않는 출처 |

`place_type`은 MVP에서 `CAFE`만 사용한다. 음식점 등으로 확장할 때 허용값과 추천 로직을 함께 변경한다.

### 4-3. 시설값

`curated_place`의 현재값은 항상 값이 있으며, 확인하지 못한 경우 `UNKNOWN`을 사용한다.

| 시설 | 현재값 허용값 | 의미 |
|---|---|---|
| 콘센트 `power_level` | `UNKNOWN`, `NONE`, `FEW`, `MANY` | 미확인 / 없음 / 적음 / 많음 |
| 좌석 `seat_level` | `UNKNOWN`, `FEW`, `MEDIUM`, `MANY` | 미확인 / 적음 / 보통 / 많음 |
| 와이파이 `wifi_status` | `UNKNOWN`, `AVAILABLE`, `UNAVAILABLE` | 미확인 / 가능 / 불가 |
| 예약 `reservation_status` | `UNKNOWN`, `AVAILABLE`, `UNAVAILABLE` | 미확인 / 가능 / 불가 |
| 규모 `size_level` | `UNKNOWN`, `SMALL`, `MEDIUM`, `LARGE` | 미확인 / 소형 / 중형 / 대형 |

`place_submission`과 `facility_report`에서는 제출자가 답하지 않은 시설을 `NULL`로 표현한다. 따라서 승인 전 값에는 `UNKNOWN`을 넣지 않고 다음 값 또는 `NULL`만 허용한다.

| 제보 필드 | 허용값 |
|---|---|
| `power_level` | `NONE`, `FEW`, `MANY`, `NULL` |
| `seat_level` | `FEW`, `MEDIUM`, `MANY`, `NULL` |
| `wifi_status` | `AVAILABLE`, `UNAVAILABLE`, `NULL` |
| `reservation_status` | `AVAILABLE`, `UNAVAILABLE`, `NULL` |
| `size_level` | `SMALL`, `MEDIUM`, `LARGE`, `NULL` |

브랜드 시설 힌트의 `LIKELY_AVAILABLE`은 위 DB enum에 추가하지 않는다. API 응답 전용 추정값이며,
`curated_place.wifi_status=AVAILABLE` 같은 승인값보다 우선할 수 없다.

### 4-4. 제출과 관리자

| 필드 | 허용값 | 의미 |
|---|---|---|
| `submitter_type` | `ANONYMOUS` | 계정 없이 공개 입력 경로로 들어온 제출 |
|  | `GDG` | 프로젝트 구성원·협력자의 확인 |
|  | `ADMIN` | 관리자가 직접 확인해 등록 |
|  | `SYSTEM` | 허용된 외부 자료를 자동 수집해 등록 |
| `source_type` | `GITHUB` | 공개 저장소의 구조화 자료 |
|  | `BLOG` | 검색 API로 발견한 검수용 블로그 URL |
|  | `OTHER` | 그 밖의 허용된 외부 근거 |
|  | `NULL` | 사용자·GDG·관리자의 직접 제보처럼 외부 원출처가 없음 |
| `report_status` | `PENDING` | 관리자 검수 전 |
|  | `APPROVED` | 승인되어 현재 시설값에 반영됨 |
|  | `REJECTED` | 근거 부족·충돌 등으로 반려됨 |
| `submission_status` | `PENDING` | 신규 장소 제안 검수 전 |
|  | `APPROVED` | 자체 장소를 생성하거나 기존 장소에 병합함 |
|  | `REJECTED` | 신규 장소 제안을 반려함 |
| `admin.admin_status` | `ACTIVE` | 로그인 및 검수 가능 |
|  | `DISABLED` | 로그인 및 신규 검수 불가 |

`submitter_type`은 클라이언트가 임의로 신뢰 등급을 고르는 값이 아니다. 인증 상태와 입력 경로를 보고 서버가 정한다.
익명 공개 API는 항상 `ANONYMOUS`, 내부 적재는 `SYSTEM`으로 정한다. `SYSTEM` 제출은
`source_type`과 `evidence_reference`가 반드시 필요하다. `source_type`이 있으면
`evidence_reference`도 있어야 한다. 반대로 직접 제보는 `source_type = NULL`을 허용한다.

`observed_at`은 출처가 실제 관찰일을 명확히 제공할 때만 기록한다. GitHub의 단순 등록일처럼 관찰일인지
불명확한 날짜는 넣지 않는다. DB 적재 시각은 기존 `created_at`이 담당하므로 `collected_at`을 추가하지 않는다.
저장소명·라이선스·사용 커밋은 행마다 반복하지 않고 `THIRD_PARTY_DATA_LICENSES.md`에서 데이터셋 단위로 관리하며,
각 행의 `evidence_reference`에는 가능하면 커밋 SHA가 포함된 고정 URL을 사용한다.

---

## 5. NULL과 UNKNOWN 규칙

`NULL`과 `UNKNOWN`을 같은 뜻으로 쓰지 않는다.

| 상황 | 표현 | 이유 |
|---|---|---|
| 자체 장소의 시설을 아직 모름 | `UNKNOWN` | 현재 상태 컬럼은 항상 해석 가능한 값을 가져야 한다. |
| 장소 제안·시설 제보에서 제출자가 해당 시설을 답하지 않음 | `NULL` | 부분 제출에서 ‘미확인이라고 주장함’이 아니라 ‘입력하지 않음’이다. |
| 확정 전인 방의 장소 정보 | `NULL` | 아직 스냅샷 자체가 존재하지 않는다. |
| 자체 장소가 Kakao와 연결되지 않음 | `kakao_place_id = NULL` | 자체 자료만으로도 장소가 존재할 수 있다. |
| 검수 전 제보 | 검수자·검수시각·반려사유 `NULL` | 아직 관리자 판단이 없다. |
| 승인된 제보의 반려 사유 | `NULL` | 반려가 아니므로 사유가 없다. |

추가 무결성 규칙은 다음과 같다.

- 시설 제보는 다섯 개 제보값 중 적어도 하나가 `NULL`이 아니어야 한다.
- 신규 장소 제안은 상호·도로명주소와 다섯 시설값 중 하나 이상이 필요하다.
- 위도와 경도는 둘 다 채우거나 둘 다 비운다.
- `PENDING` 제안·제보는 `reviewed_by_admin_id`, `reviewed_at`, `rejection_reason`이 모두 `NULL`이다.
- `APPROVED` 제안·제보는 검수자와 검수시각이 필요하고, 반려 사유는 `NULL`이다.
- `REJECTED` 제안·제보는 검수자·검수시각·반려 사유가 모두 필요하다.
- `PENDING` 장소 제안은 검수자·검수시각·반려사유·`resolved_curated_place_id`가 모두 `NULL`이다.
- `APPROVED` 장소 제안은 검수자·검수시각·해결 장소가 필요하고 반려사유는 `NULL`이다.
- `REJECTED` 장소 제안은 검수자·검수시각·반려사유가 필요하고 해결 장소는 `NULL`이다.

---

## 6. 신규 장소 제안·시설 제보 상태 전이

### 6-1. 신규 장소 제안

```text
익명·GDG·관리자·SYSTEM 제출
              │
              ▼
           PENDING
          /       \
     승인/병합      반려
       ▼             ▼
   APPROVED       REJECTED
       │
       └─ resolved_curated_place_id
```

- 익명 사용자는 계정 행 없이 제출하며 `place_submission.id`가 관리 단위다.
- 승인 시 새 `curated_place`를 만들거나 관리자가 기존 중복 장소를 선택해 병합한다.
- 승인된 시설값은 `curated_place`의 현재값으로 복사하고 원래 제출 스냅샷은 그대로 보존한다.
- 장소 생성·병합, 시설값 반영, 제출 상태 변경은 하나의 트랜잭션이다.
- 반려된 제출도 삭제하지 않아 중복 제안과 운영 판단을 다시 확인할 수 있게 한다.

### 6-2. 기존 장소 시설 제보

```text
제보 생성
   │
   ▼
PENDING ──승인──> APPROVED
   │                  │
   └────반려────> REJECTED
```

- 하나의 제보에는 최종 검수 결과 하나만 둔다. 승인·반려 이력 테이블은 MVP에서 만들지 않는다.
- `PENDING`에서 `APPROVED` 또는 `REJECTED`로만 이동한다. 처리된 제보를 다시 대기 상태로 되돌리지 않는다.
- 승인할 때 제보값 중 `NULL`이 아닌 항목만 `curated_place`의 현재 시설값에 덮어쓴다.
- 반려할 때는 `curated_place`의 현재 시설값을 바꾸지 않는다.
- 승인 처리와 현재값 갱신은 하나의 트랜잭션으로 처리해야 한다. 둘 중 하나만 성공하면 제보 상태와 화면값이 어긋난다.
- 서로 충돌하는 제보가 있으면 관리자가 근거와 관찰 시각을 비교해 승인 여부를 결정한다. 단순 다수결로 자동 확정하지 않는다.

---

## 7. 식별자와 유일성

| 대상 | 기본키 | 추가 유일성 | 이유 |
|---|---|---|---|
| `station_nodes` | `id` | `node_key` | ETL 원본 노드를 안정적으로 참조한다. |
| `station_edges` | `id` | 없음 | 같은 두 노드 사이에 서로 다른 성격의 간선이 존재할 수 있다. |
| `room` | `id` | `code` | 내부 조인용 키와 외부 접근용 코드를 분리한다. `host_token`은 방 코드와 함께 검증한다. |
| `participant` | `id` | `(room_id, nickname)` | 참가자는 독립 식별이 필요하지만, 닉네임은 방 안에서 겹치면 안 된다. |
| `curated_place` | `id` | `kakao_place_id`(값이 있을 때) | Kakao에 없는 자체 장소도 허용하면서 중복 연결은 막는다. |
| `curated_place_station` | `(curated_place_id, station_name)` | 기본키 자체 | 두 부모를 잇는 연결 엔티티라 별도 ID가 필요 없다. |
| `place_submission` | `id` | 없음 | 같은 장소에 대한 여러 익명 제안과 반려 원본을 각각 보존한다. |
| `facility_report` | `id` | 없음 | 여러 제보가 같은 장소와 같은 값에 대해 반복될 수 있다. |
| `admin` | `id` | `login_id` | 로그인 식별자는 중복될 수 없다. |

`participant.id`를 없애고 `(room_id, nickname)`을 기본키로 만들지 않는다. 닉네임 변경이나 삭제 API에서 문자열 복합키가 전파되고, 다른 테이블이 참가자를 참조할 때 키가 불안정해지기 때문이다.

---

## 8. 장소 데이터의 저장 경계

### 저장하는 것

- 운영팀이 직접 확보한 장소 기본정보
- 익명 사용자가 제출한 신규 카페 기본정보와 부분 시설값 원본
- GitHub 등 공개 자료를 바탕으로 출처를 남긴 신규 장소 제안과 시설 제보
- 소상공인 상가정보에서 역 주변 카페 후보의 이름·업종·주소·좌표를 보조 확인한 기본정보
- 사용자·GDG 구성원이 제출한 구조화된 시설값
- 관리자 승인 후의 현재 시설값
- 방에서 최종 확정한 장소의 최소 스냅샷

### 저장하지 않는 것

- Kakao Local API의 검색 결과 목록과 전체 응답
- 네이버·카카오 리뷰 문장 원문
- Daum 블로그 검색 결과의 제목·요약문과 블로그 본문·이미지. 검수용 URL과 게시일 후보만 남긴다.
- 다른 서비스가 독자적으로 구축한 시설 데이터의 무단 복제
- 크기만으로 추정한 콘센트·와이파이 값을 확인된 사실처럼 저장한 데이터

Kakao 실시간 장소를 확정할 수는 있다. 이때 `room`에는 결과 화면을 다시 보여주기 위한 최소 스냅샷만 저장하며, 이를 `curated_place`로 자동 승격하지 않는다.

MVP 자체 시드는 일반 카페만 다룬다. 도서관·코워킹스페이스는 여러 명이 대화하는 일반 카페와 이용 조건이
달라 제외한다. TourAPI·Foursquare·OSM은 각각 관광 콘텐츠 편향, 국내 커버리지·저장 조건, 시설 태그 희소성과
ODbL 관리 부담 때문에 MVP 수집원에서 제외한다.

---

## 9. 삭제·노출·폐업 규칙

- 자체 장소의 폐업이 확인되면 행을 삭제하기보다 `visibility_status = 'HIDDEN'`으로 바꾼다. 기존 제보와 확정 기록의 맥락을 보존하기 위해서다.
- 승인·반려된 `place_submission`은 원본과 관리자 판단을 보존하기 위해 물리 삭제하지 않는다.
- 폐업이 의심되거나 정보가 오래됐지만 아직 확정하지 못했다면 `REVIEW_REQUIRED`로 두고 검토 대상으로 분리한다.
- 자체 장소를 물리 삭제해야 한다면 연결된 `curated_place_station`은 함께 삭제할 수 있지만, `facility_report` 보존 여부를 먼저 결정해야 한다. 목표 ERD는 실수로 원자료가 사라지지 않도록 장소 삭제를 제한한다.
- 관리자는 검수 기록의 주체이므로 계정을 삭제하지 않고 `DISABLED`로 전환한다.
- 방을 삭제하면 참가자는 함께 삭제한다. 참가자는 방 밖에서 의미가 없기 때문이다.

---

## 10. 모임 도메인 규칙

- 예상 인원은 3~8명, 실제 참가자는 최대 8명이다(2026-09-11 합의). 현재 모임 생성 코드와 DB CHECK는 하한 3만 검사하며 상한 반영은 예정이다.
- 중간역 추천은 실제 참가자 3명 이상부터 가능하다.
- 실제 참가자 수가 예상 인원을 넘어도 입력을 허용한다.
- 같은 방에서도 닉네임 중복을 허용하며 참가자는 id로 식별한다.
- 참가자는 로그인 계정이 아니며, 한 사람이 여러 참가자를 대리 입력할 수 있다.
- 참가자 출발역과 확정 중간역은 메모리 `STATION`에 존재하는 표시 이름이어야 한다.
- 재확정은 최신 스냅샷을 덮어쓰며, MVP에서는 확정 이력을 보관하지 않는다.
- 모임 예정 일시는 표시·공유용이며 중간역 계산이나 영업시간 판정에 사용하지 않는다.

---

## 11. 물리 반영 순서

1. 새 Flyway 마이그레이션에서 `curated_place`, `curated_place_station`, `admin`, `place_submission`, `facility_report`를 만든다.
2. `room`의 확정 장소 스냅샷을 `CURATED`와 `KAKAO_LIVE` 모두 표현할 수 있게 변경한다.
3. 기존 V2의 `place`, `station_collection`을 새 구조로 옮길 데이터가 있는지 확인한다.
4. 이관 후 구 테이블을 제거한다. 이미 적용된 V2~V6 파일은 수정하지 않는다.
5. JPA 엔티티와 enum을 V5 스키마에 맞춘다. 신규 엔티티 5개와 `Room` 공통 장소 스냅샷까지 완료됐다.
6. V6에서 GitHub 검수 후보 39곳을 `place_submission(PENDING)`으로 적재했다.
7. `ddl-auto: validate`와 테스트로 문서·마이그레이션·엔티티의 일치를 확인한다.

---

## 12. 문서 기준

| 문서 | 역할 |
|---|---|
| `docs/erd-chen.drawio` | 개념·논리 모델과 관계 의미 |
| `docs/erd.md` | 적용된 V10 물리 테이블, 키, 인덱스, 삭제 정책 설명 |
| `docs/erd.dbml` | 물리 ERD를 다시 그릴 수 있는 원본 |
| `docs/domain.md` | 값의 의미, 상태 전이, NULL·UNKNOWN 규칙 |
| `docs/api.md` | 외부 요청·응답 계약 |

물리 구현 중 문서와 코드가 충돌하면 조용히 코드에 맞추지 않는다. 먼저 어떤 도메인 결정이 바뀌었는지 확인한 뒤 세 문서와 마이그레이션을 함께 갱신한다.


## 관리자 권한과 인증 — 2026-09-10

- admin.role: REVIEWER(기본), OPERATOR, SUPER_ADMIN. admin_status와 독립.
- REVIEWER는 검수, OPERATOR는 검수+운영 조회, SUPER_ADMIN은 계정/역할 관리까지. 미구현 기능은 경로 권한만 예약.
- 매 보호 요청마다 DB 역할/활성 상태 확인. 명시하지 않은 경로와 메서드는 기본 차단.
- 관리자만 메모리 세션 사용. 5번째 인증 실패부터429, 15분 잠금, 성공 초기화, 실패 후15분 무시도 시 누적 만료.
- 세션/실패 횟수는 DB에 저장하지 않으며 재시작 시 초기화. CSRF/서버오류는 인증 실패에 포함하지 않음.
- 공개 제안은 시설 최소1개, 모르는 값은 null. 대기중 ID 중복 허용, 등록된 ID409. 기존 ID 없는 장소는 감지 불가.
- [보안 검토 및 잔여 작업](admin-security-review-2026-09-10.md).

## 2026-09-12 익명 별점 합의 반영

[익명 별점 목표 설계](anonymous-rating-design-2026-09-12.md)를 따른다. place_rating은 공통 장소 ID·익명 식별값·점수로 구성하며 장소 ID+익명 식별값 복합 PK로 유일성을 보장한다. 같은 식별값의 재평가는 점수만 수정하고 평가 수를 늘리지 않는다. 평균·평가 수는 AVG/COUNT 조회로 계산한다. 회원·평가 이력·별도 집계 테이블은 추가하지 않는다. 점수는 INT·정수 1~5점이며 CHECK (score BETWEEN 1 AND 5)를 적용한다. API도 정수·범위를 검사한다. 평균은 소수 첫째 자리까지 반올림하고, 평가가 없으면 평균 null·평가 수 0, 화면에는 평가 없음을 표시한다. 익명 식별값은 Expo 프론트가 안전한 난수 UUID를 생성·기기에 보관해 재사용한다. DB 목표는 CHAR(36), 요청 전달 위치와 별점 API 세부 계약은 후속이다. 실제 DB/JPA는 V11 유지이며 목표 ERD만 변경했다. 과거 평가 구조 미설계 기록보다 이 합의를 우선한다.

2026-09-12 후속: [장소 API 계약](place-api-contract-2026-09-12.md)에 저장 시 공통 ID 발급·상세/도보 분리·응답 항목·Expo 익명 UUID 합의를 기록했다. 과거 미정 기록보다 우선하며 실제 구현은 후속이다.

2026-09-12 사진 전송 확정: POST /api/place-submissions에 multipart/form-data로 submission(JSON)과 photos(JPEG 0~5개)를 한 요청으로 전송한다. 백엔드가 검증 후 비공개 저장하며 승인 사진만 제공한다. 접수 실패 시 이번 요청의 업로드 파일을 정리한다. 저장소 제공처·접근 URL·오류 세부는 후속이다. [상세 계약](submission-photo-design-2026-09-11.md#사진-전송-계약--2026-09-12). 실제 구현은 미적용.

</details>
