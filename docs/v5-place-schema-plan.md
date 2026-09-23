> **2026-09-23 문서 분류: 당시 설계·검증 이력.** V5 전환 설계와 당시 검증을 보존한다. 현재 물리 버전은 V21이고 신규/수정 제보는 카카오 ID 기반으로 같은 API를 사용한다. facility_report는 남아 있으나 신규 공개 API는 없다.
>
> [현재 시스템 상태](current-system-status.md) · [현재 API](api.md). 아래의 '현재', '미구현', '다음 작업'은 해당 기록 날짜 기준이다.

> **역사 문서:** 2026-09-01 V5 전환 당시 계획이다. 현재 V10 적용 상태와 구현 여부는 [ERD](erd.md), [API](api.md), [보안 검토](admin-security-review-2026-09-10.md)를 따른다.

# V5 장소·시설 스키마 전환 계획

> 작성일: 2026-09-01  
> 상태: V5 확장·엔티티 매핑·V6 초기 시드 완료 — Repository·서비스/API 전  
> 기준 문서: `docs/erd.dbml`, `docs/erd.md`, `docs/domain.md`

## 1. 목표

V2의 Kakao 응답 캐시인 `place`·`station_collection`을 새 기능에서 사용하지 않고, 다음 책임을 분리한다.

- `curated_place`: 서비스가 관리하는 장소 기본정보와 승인된 시설 현재값
- `curated_place_station`: 자체 장소와 가까운 논리 역의 연결 및 직선거리
- `place_submission`: 익명 사용자·GDG·관리자·자동 수집기가 제출한 승인 전 신규 장소 원본
- `facility_report`: 승인된 장소에 대한 승인 전 시설 수정 제보 원본
- `admin`: 신규 장소 제안과 시설 수정 제보의 승인·반려 주체
- `room.confirmed_place_*`: CURATED와 KAKAO_LIVE를 모두 표현하는 확정 스냅샷

Kakao Local API 응답은 요청 메모리에서만 사용한다. Kakao 장소의 영구 저장 범위는 장소 ID와 랜딩 URL로
제한하며, 이름·주소·좌표를 자체 장소 기본정보의 원본으로 복제하지 않는다.

## 2. 이번에 확정하는 생명주기

신규 장소 제안과 기존 장소 시설 제보는 서로 다른 입력이다. 익명 사용자는 계정 없이 제안할 수 있고,
제안 행 자체의 ID로 관리한다.

```text
[익명 사용자·GitHub 등 신규 장소 제안]
             ↓
place_submission(PENDING)
    ├─ 승인 → APPROVED + curated_place 생성 또는 기존 장소와 병합
    └─ 반려 → REJECTED, 제안 원본은 보존

[이미 승인된 장소의 시설 수정 제보]
             ↓
facility_report(PENDING)
    ├─ 승인 → APPROVED + curated_place 현재 시설값에 병합
    └─ 반려 → REJECTED, 현재값은 변경하지 않음
```

`place_submission`에는 제안 당시의 상호·주소·좌표와 부분 시설값을 스냅샷으로 남긴다. 관리자가 승인하면
하나의 트랜잭션에서 `curated_place`를 생성하거나 기존 중복 장소에 병합하고
`resolved_curated_place_id`를 기록한다. `facility_report`는 이미 승인된 장소의 후속 시설 수정에만 사용한다.

현재 정규화 파일의 45행은 다음처럼 다룬다.

| 구분 | 행 수 | V6 적재 대상 | 승인 후 |
|---|---:|---|---|
| 검수 후보 | 39 | SYSTEM/GITHUB `place_submission(PENDING)` 39행 | 관리자 승인분만 `curated_place`로 전환 |
| 폐업 확인 | 6 | 서비스 DB에는 넣지 않고 정규화·검증 파일에 보존 | 없음 |

폐업 6행은 이미 반려할 이유가 확정된 과거 자료이므로 관리자 대기 목록을 오염시키지 않는다. 중복 재수집 방지와
근거 보존은 정규화·영업상태 검증 파일이 담당한다.

## 3. 1km와 무관한 저장, 거리에 따른 조회

1km는 데이터 수집·보존의 경계가 아니다. 좌표가 있는 장소는 삭제하지 않고 가까운 지원 역 세 곳과 연결한다.

`curated_place_station`에 다음 컬럼을 추가한다.

```text
straight_line_distance_meters INT NOT NULL
```

- 역 중심점과 장소 좌표의 Haversine 직선거리를 정수 미터로 저장한다.
- 도보 경로나 도보시간으로 표현하지 않는다.
- 장소당 가까운 지원 역 최대 3개를 연결한다.
- 기본 조회는 1km 이내, 후보가 부족할 때 1.5km·2km로 넓히는 정책을 서비스 계층에서 적용할 수 있다.
- 2km 밖의 장소도 `curated_place`에서 삭제하지 않는다.
- 좌표가 없는 후보는 장소와 시설 제보만 먼저 보관하고, 좌표를 보완한 뒤 역 연결을 만든다.

현재 좌표가 있는 제안은 30/39행이다. 다만 `curated_place_station`은 PENDING 제안에 만들지 않고,
관리자 승인으로 `curated_place`가 된 장소에만 최대 3행씩 만든다. 30곳이 모두 승인된다면 최대
`30 × 3 = 90행`이다. 인천·경기 9행은 좌표 보완 전까지 역 연결을 만들지 않는다.

조회 인덱스는 다음 순서를 사용한다.

```text
INDEX (station_name, straight_line_distance_meters, curated_place_id)
```

역으로 좁힌 뒤 거리순으로 읽는 실제 조회 패턴과 맞기 때문이다. PK는 기존처럼
`(curated_place_id, station_name)`을 유지해 같은 장소―역 연결의 중복을 막는다.

## 4. V5 변경 범위

V5는 **확장 단계**로 두고 기존 테이블을 바로 삭제하지 않는다.

1. `curated_place` 생성
2. `curated_place_station` 생성
3. `admin` 생성
4. `place_submission` 생성
5. `facility_report` 생성
6. `room`에 출처 공통 확정 장소 컬럼 추가
   - `confirmed_place_source`
   - `confirmed_place_source_id`
   - `confirmed_place_address`
   - `confirmed_place_latitude`
   - `confirmed_place_longitude`
7. 기존 `room.confirmed_place_kakao_id` 값이 있다면 `KAKAO_LIVE`와 공통 ID 컬럼으로 복사
8. CHECK·UNIQUE·FK·조회 인덱스 추가

V5에서는 다음 작업을 하지 않는다.

- GitHub 시드 적재
- 관리자 계정·비밀번호 시드
- V2의 `place`, `station_collection` 삭제
- Kakao 응답의 이름·주소·좌표 이관

기존 테이블을 바로 삭제하지 않는 이유는 새 JPA 코드로 전환하기 전에 구 코드의 부팅 경로를 끊지 않기 위해서다.
스키마 확장 → JPA 전환 → 데이터 적재 → 레거시 제거 순서로 가면 실패 지점을 작게 나눌 수 있다.

## 5. V5 이후 마이그레이션 순서

| 단계 | 내용 | 완료 조건 |
|---|---|---|
| V5 | 신규 장소 제안·장소·시설 스키마와 room 확장 | Flyway 적용 및 기존 JPA로 부팅 가능 |
| JPA 엔티티 전환 | ✅ 새 엔티티·enum, room 스냅샷 필드 반영 | `ddl-auto: validate` 통과 |
| V6 | ✅ 정규화된 GitHub 초기 시드 | `place_submission(PENDING)` 39행·좌표 30/39·폐업 유입 0 검증 |
| 애플리케이션 전환 | 신규 Repository·승인 트랜잭션·API와 혼합 조회 | 승인 상태와 추천 결과의 일관성 검증 |
| 후속 정리 | `place`, `station_collection`, 구 Kakao 전용 컬럼 제거 | 코드 참조 0건·기존 행 수 확인·부팅 검증 |

레거시 제거 버전 번호는 승인 흐름과 새 조회 코드의 전환 결과를 확인한 뒤 정한다. 이미 적용된 V2~V6는 수정하지 않는다.

## 6. 핵심 무결성 규칙

### `curated_place`

- `visibility_status`: `ACTIVE`, `REVIEW_REQUIRED`, `HIDDEN`
- 시설 현재값은 NOT NULL이며 미확인은 `UNKNOWN`
- 위도와 경도는 둘 다 채우거나 둘 다 비운다.
- `kakao_place_id`는 NULL 허용 UNIQUE다.
- 폐업은 행 삭제가 아니라 `HIDDEN`으로 표현한다.

### `curated_place_station`

- PK: `(curated_place_id, station_name)`
- `straight_line_distance_meters >= 0`
- `curated_place_id`만 물리 FK다. 논리 역은 메모리의 `StationIndex`가 관리한다.

### `facility_report`

- 다섯 시설 제보값 중 하나 이상은 NOT NULL이어야 한다.
- `SYSTEM` 제보는 `source_type`과 `evidence_reference`가 필수다.
- `PENDING`은 검수자·검수시각·반려사유가 모두 NULL이다.
- `APPROVED`는 검수자·검수시각이 필요하고 반려사유는 NULL이다.
- 승인 시 NULL이 아닌 시설값만 `curated_place`의 현재값에 병합한다.

### `place_submission`

- `submitter_type`: `ANONYMOUS`, `GDG`, `ADMIN`, `SYSTEM`
- `SYSTEM` 제출은 `source_type`과 `evidence_reference`가 필수다.
- 제안 상호와 도로명주소는 필수이며 좌표는 둘 다 채우거나 둘 다 비운다.
- 다섯 시설 제안값 중 하나 이상은 NOT NULL이어야 한다.
- `PENDING`은 검수자·검수시각·반려사유·해결 장소가 모두 NULL이다.
- `APPROVED`는 검수자·검수시각·`resolved_curated_place_id`가 필요하고 반려사유는 NULL이다.
- `REJECTED`는 검수자·검수시각·반려사유가 필요하고 해결 장소는 NULL이다.
- 승인 시 새 `curated_place` 생성 또는 기존 장소 병합과 상태 변경을 하나의 트랜잭션으로 처리한다.

### `room`

- `confirmed_place_source`: `CURATED`, `KAKAO_LIVE`, NULL
- `confirmed_place_source_id`는 출처별 ID를 문자열 스냅샷으로 저장한다.
- KAKAO_LIVE의 영구 저장값은 장소 ID와 랜딩 URL로 제한한다.
- CURATED는 우리 데이터이므로 이름·주소·좌표를 확정 스냅샷으로 보존할 수 있다.

## 7. 구현 확인 목록

- [x] 익명 사용자의 신규 카페·시설정보 제안과 관리자 승인 흐름을 MVP에 포함
- [x] 신규 장소 제안은 `place_submission`, 기존 장소 시설 수정은 `facility_report`로 분리
- [ ] 장소당 가까운 지원 역 3개 연결 승인
- [x] V5는 확장만 하고 레거시 삭제는 후속으로 미루는 방식 적용
- [x] `docs/erd.md`, `docs/domain.md`, Chen ERD에 거리 필드와 생명주기 반영
- [x] V5 SQL 작성 전 현재 `place`·`station_collection` 행 수 확인 — 모두 0행
- [x] V5 SQL을 기존 JPA 코드와 분리해 적용·검증
- [x] V5 JPA 엔티티 변경을 작은 단위로 구현·검증
- [ ] V5 신규 Repository와 승인 트랜잭션·API 구현

## 8. 검증 기준

V5 구현은 다음을 모두 만족해야 완료다.

1. 빈 DB에서 V1~V5가 순서대로 적용된다.
2. V1~V4가 적용된 기존 DB에서 V5가 데이터 손실 없이 적용된다.
3. 기존 `place`·`station_collection`은 V5 직후 그대로 남는다.
4. CHECK·UNIQUE·FK가 잘못된 상태를 실제로 거부한다.
5. JPA 전환 후 `ddl-auto: validate`가 통과한다.
6. 익명 제출에는 사용자 FK가 없어도 PENDING 행이 생성되고, 관리자의 승인·반려 FK가 보존된다.
7. 일반 테스트가 외부 API와 실제 DB 없이 통과한다.

### 2026-09-01 V5 SQL 검증 결과

- V1~V4가 적용된 로컬 MySQL을 V5로 올렸고 Flyway가 마이그레이션 5개를 모두 검증했다.
- 신규 테이블 5개와 `room` 공통 스냅샷 컬럼 5개가 생성됐다.
- 레거시 `place`·`station_collection`은 삭제하지 않았고 적용 전 행 수는 모두 0이었다.
- 기존 JPA 코드로 `ddl-auto: validate`와 애플리케이션 부팅이 통과했다.
- 전체 일반 테스트가 외부 API 호출 없이 통과했다.
- 신규 엔티티 5개와 `Room` 공통 스냅샷 매핑은 실제 MySQL V5에서 `ddl-auto: validate`와 단위 테스트를 통과했다.
- 빈 DB의 V1~V5 적용과 나머지 새 JPA 엔티티 검증은 다음 단계에 남아 있다.
