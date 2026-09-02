# API 명세

*2026-08-24 작성, 2026-09-01 V5 SQL·JPA 적용 상태 반영. 상태 표시: ✅ 구현됨 / 🔶 설계됨(미구현)*

Base URL — 로컬 `http://localhost:8080`
Swagger — `/swagger-ui.html` · OpenAPI JSON — `/v3/api-docs`

현재 `/v3/api-docs`에는 구현된 확인용 API만 나타난다. Room·장소 API 구현 전에는 이 문서를
프론트 계약으로 사용하고, 구현 후에는 OpenAPI JSON을 클라이언트 코드 생성의 기준으로 전환한다.

---

## 공통 규약

### 응답 봉투

모든 응답은 `ApiResponse<T>` 로 감싼다. 컨트롤러가 `ResponseEntity` 를 직접 반환하지 않는다.

```jsonc
// 성공
{ "success": true, "data": { ... }, "error": null }

// 실패
{ "success": false, "data": null, "error": { "code": "STATION_NOT_FOUND", "message": "그런 역이 없다" } }
```

**HTTP 상태코드를 제대로 쓴다.** 성공은 200/201, 실패는 400/404/500.
`success` 만 보고 판단하지 말고 상태코드도 같이 볼 것.

### 에러 코드

| code | HTTP | 뜻 |
|---|---|---|
| `STATION_NOT_FOUND` | 404 | 그런 역이 없다 |
| `INVALID_PARAMETER` | 400 | 요청 값이 올바르지 않다 |
| `INTERNAL_ERROR` | 500 | 서버 내부 오류 |

*(room 관련 코드는 구현하며 추가한다 — `ROOM_NOT_FOUND`, `FORBIDDEN`, `NOT_ENOUGH_PARTICIPANTS` 등)*

### 시간 표기

초 단위 정수와 사람이 읽는 문자열을 **둘 다** 준다.

```jsonc
{ "seconds": 1907, "duration": "31분 47초" }
```

---

## 1. 지하철 조회

### ✅ `GET /api/subway/stations`

역 이름 목록. **프론트 자동완성용.** 사용자가 역명을 직접 타이핑하지 않게 해서
오타·표기 흔들림을 원천 차단한다.

| 파라미터 | 필수 | 기본 | 설명 |
|---|---|---|---|
| `q` | ✕ | `""` | 부분 일치 검색어. 비우면 전체 |

```jsonc
{ "success": true, "data": ["강남", "강남구청", ...] }
```

> 동명이역은 `양평(5호선)` / `양평(경의·중앙선)` 처럼 노선이 붙는다.
> **이 값을 그대로 다른 API 에 넘겨야 한다.** 괄호를 떼면 다른 역이 된다 (→ question.md Q18)

### ✅ `GET /api/subway/distance`

두 역 사이 소요시간. 엔진 확인용.

| 파라미터 | 필수 | 설명 |
|---|---|---|
| `from` | ○ | 출발역 이름 |
| `to` | ○ | 도착역 이름 |

```jsonc
{
  "success": true,
  "data": {
    "from": "강남", "to": "상봉",
    "seconds": 1907, "duration": "31분 47초",
    "transfers": 1, "transferSeconds": 427
  }
}
```

---

## 2. 위치 입력 보조 🔶

중간지점 계산 자체는 계속 **지하철역 이름**을 입력으로 사용한다. 주소나 현재 위치를 선택한 경우에도
서버가 가까운 지원 역을 **최대 2개** 제시하고, 사용자가 그중 실제 출발역 하나를 고른 뒤 참가자로 등록한다.

정확한 주소와 좌표는 방이나 참가자 테이블에 저장하지 않는다. 따라서 이 기능 때문에 ERD를 변경하지 않는다.

### 🔶 `GET /api/locations/search`

주소 또는 건물명을 검색해 좌표 후보를 반환한다. Kakao Local API 호출은 백엔드에서 수행한다.
비용을 줄이기 위해 먼저 주소 검색을 1회 호출하고, 결과가 없을 때만 키워드 검색으로 보완한다.
프론트는 글자를 입력할 때마다 호출하지 않고, 검색 버튼 또는 디바운스를 사용한다.

| 파라미터 | 필수 | 설명 |
|---|---|---|
| `query` | 예 | 주소 또는 건물명. 앞뒤 공백 제거 후 2자 이상 |

```jsonc
{
  "success": true,
  "data": {
    "query": "서울 강남구 강남대로 396",
    "candidates": [
      {
        "label": "강남역 인근",
        "address": "서울 강남구 강남대로 396",
        "latitude": 37.4979,
        "longitude": 127.0276
      }
    ]
  }
}
```

### 🔶 `POST /api/locations/nearest-stations`

선택한 주소의 좌표 또는 브라우저가 제공한 현재 좌표에서 가까운 지원 역을 거리순으로 **최대 2개** 반환한다.
이 계산은 DB에 적재된 역 좌표를 사용하므로 외부 API를 호출하지 않는다.

```jsonc
// 요청
{ "latitude": 37.4979, "longitude": 127.0276 }

// 응답
{
  "success": true,
  "data": {
    "stations": [
      { "name": "강남", "lineNames": ["2호선", "신분당선"], "distanceMeters": 180 },
      { "name": "역삼", "lineNames": ["2호선"], "distanceMeters": 920 }
    ]
  }
}
```

- **현재 위치:** 브라우저 위치 권한 → 이 API 호출 → 역 2개 중 하나 선택
- **주소 입력:** `/api/locations/search` → 주소 후보 선택 → 이 API 호출 → 역 2개 중 하나 선택
- 최종 참가자 등록에는 사용자가 고른 역 이름만 보내며 정확한 주소와 좌표는 저장하지 않는다.
- 가까운 역은 직선거리 기준이다. 도보 경로나 지하철 출입구 위치까지 정확히 반영한다는 의미는 아니다.
- 서비스 권역 밖 좌표를 거절할 최대 거리 기준은 별도 합의 후 확정한다.

---

## 3. 중간지점 (확인용)

### ✅ `GET /api/midpoints`

역 이름을 직접 나열해 중간지점을 계산한다.
**서비스 흐름용이 아니라 §9 회의에서 조합을 바꿔가며 비교하기 위한 것**이다.
실제 서비스는 아래 `GET /api/rooms/{code}/midpoints` 를 쓴다.

| 파라미터 | 필수 | 기본 | 설명 |
|---|---|---|---|
| `stations` | ○ | | 출발역 목록 (쉼표 구분) |
| `limit` | ✕ | `3` | 후보 개수 |
| `minGapSeconds` | ✕ | `480` | 후보 간 최소 간격. 도보권 역이 같이 나오는 것을 막는다 (§9-4) |

```jsonc
{
  "success": true,
  "data": {
    "participants": ["강남", "홍대입구", "건대입구"],
    "examinedStations": 658,
    "minGapSeconds": 480,
    "candidates": [
      {
        "rank": 1,
        "station": "한양대",
        "worstScore": 1530,          // 정렬 기준 (환승 페널티 포함). 실제 시간이 아니다
        "worstSeconds": 1530,        // 최악 참가자의 실제 소요초
        "worstDuration": "25분 30초",
        "worst": {                   // 최악인 사람 "한 명"의 실제 기록
          "participant": "홍대입구",
          "seconds": 1530, "duration": "25분 30초",
          "transfers": 0, "transferSeconds": 0, "score": 1530
        },
        "totalSeconds": 3600,        // 전원 합 — §9-3 논의의 핵심 숫자
        "spreadSeconds": 900,        // 최장 - 최단. 공정성 참고값
        "arrivals": [ /* 참가자별 내역 전체 */ ]
      }
    ]
  }
}
```

**`worstScore` 와 `worstSeconds` 를 둘 다 주는 이유** — 정렬은 비용 기준이고 표시는 시간 기준이라
둘이 다를 수 있다. 정렬한 값을 숨기면 *"1위인데 최악 시간이 2위보다 길다"* 는
설명 불가능한 응답이 된다.

> ⚠️ **`worst` 는 "비용 기준" 최악이라 실제 최장 시간인 사람과 다를 수 있다** (§9-3-1).
> 화면에 "가장 오래 걸리는 분"이라고 쓰면 어긋난다. 표시 기준은 팀 논의 중.

---

## 4. 모임 (room) 🔶

설문 결과로 **투표 기능은 제외**됐다. 흐름은 `링크 공유 → 참가자 입력 → 추천 → 확정` 이다.

```
POST /api/rooms                       모임 생성 → code, hostToken 수령
POST /api/rooms/{code}/participants   참가자 입력 (대리 입력 포함)
GET  /api/rooms/{code}/midpoints      중간지점 추천
GET  /api/stations/{stationName}/places      장소 후보 확인
PUT  /api/rooms/{code}/confirmation   최초 확정·재확정 (hostToken 필요)
PATCH /api/rooms/{code}               모임 일시 수정 (hostToken 필요)
GET  /api/rooms/{code}                결과 확인
```

**역 이름이 URL 에 등장하지 않는다.** 참가자를 방에 저장하므로 이후 조회는 방 코드로만 한다.

### 🔶 `POST /api/rooms`

```jsonc
// 요청
{
  "title": "스터디 모임",
  "expectedParticipantCount": 4,
  "scheduledAt": "2026-08-30T16:00:00+09:00"
}

// 응답 201
{
  "success": true,
  "data": {
    "code": "a7Bc9dEf",              // 초대 링크용. 추측 불가
    "hostToken": "550e8400-...",     // ⚠️ 생성자에게만. 확정 권한
    "title": "스터디 모임",
    "expectedParticipantCount": 4,
    "participantCount": 0,
    "scheduledAt": "2026-08-30T16:00:00+09:00",
    "status": "OPEN",
    "createdAt": "2026-08-24T18:00:00"
  }
}
```

> `hostToken` 은 **이 응답에서만 준다.** 이후 조회에서는 절대 내려보내지 않는다.
> 저장 위치는 프론트가 정한다 (백엔드는 stateless).

### 🔶 `GET /api/rooms/{code}`

```jsonc
{
  "success": true,
  "data": {
    "code": "a7Bc9dEf",
    "title": "스터디 모임",
    "expectedParticipantCount": 4,
    "participantCount": 2,
    "scheduledAt": "2026-08-30T16:00:00+09:00",
    "status": "OPEN",                       // OPEN | CONFIRMED
    "participants": [
      { "id": 1, "nickname": "민수", "station": "강남" },
      { "id": 2, "nickname": "지영", "station": "홍대입구" }
    ],
    "confirmed": null                        // status=CONFIRMED 면 아래 confirm 응답과 같은 모양
  }
}
```

### 🔶 `POST /api/rooms/{code}/participants`

**대리 입력을 지원한다.** 전원이 접속해야 하면 이탈 위험이 커서, 한 사람이
여러 명을 대신 넣을 수 있다. 그래서 "누가 넣었는지"는 기록하지 않는다.

```jsonc
// 요청
{ "nickname": "민수", "station": "강남" }

// 응답 201
{ "success": true, "data": { "id": 1, "nickname": "민수", "station": "강남" } }
```

- `station` 은 `/api/subway/stations` 가 준 값이어야 한다. 없는 역이면 `404 STATION_NOT_FOUND`
- 같은 방 안에서 `nickname` 중복 불가 → `400`

### 🔶 `DELETE /api/rooms/{code}/participants/{id}`

잘못 넣은 참가자 삭제. 응답 `204`.

### 🔶 `GET /api/rooms/{code}/midpoints`

방에 저장된 참가자로 중간지점을 계산한다. **응답 형태는 `GET /api/midpoints` 와 같다.**

| 파라미터 | 필수 | 기본 |
|---|---|---|
| `limit` | ✕ | `3` |
| `minGapSeconds` | ✕ | `480` |

- 참가자가 3명 미만이면 `400 NOT_ENOUGH_PARTICIPANTS`

`expectedParticipantCount`는 진행률 표시용이며 추천 실행 조건이 아니다. 예상 인원을 채웠더라도 실제 참가자가
3명 미만이면 추천할 수 없고, 예상 인원을 초과한 참가자 입력은 허용한다.

### 🔶 `PUT /api/rooms/{code}/confirmation`

```jsonc
// 요청
{
  "hostToken": "550e8400-...",
  "station": "한양대",
  "place": {
    "source": "KAKAO_LIVE",       // CURATED | KAKAO_LIVE
    "sourceId": "26338954",
    "name": "○○카페",
    "placeUrl": "http://place.map.kakao.com/26338954",
    "roadAddress": "서울 성동구 ...",
    "latitude": 37.5556,
    "longitude": 127.0435
  }
}

// 응답
{
  "success": true,
  "data": {
    "status": "CONFIRMED",
    "station": "한양대",
    "place": {
      "source": "KAKAO_LIVE",
      "sourceId": "26338954",
      "name": "○○카페",
      "placeUrl": "http://place.map.kakao.com/26338954",
      "roadAddress": "서울 성동구 ...",
      "latitude": 37.5556,
      "longitude": 127.0435
    },
    "confirmedAt": "2026-08-24T19:00:00"
  }
}
```

- `hostToken` 불일치 → `403`
- 이미 확정된 방에도 같은 API를 호출할 수 있다. 기존 확정 스냅샷을 새 값으로 덮어쓴다.
- 재확정 이력은 저장하지 않으며 `confirmedAt`은 마지막 확정 시각으로 갱신한다.
- `place` 전체를 생략하면 장소 없이 중간역만 확정한다.
- `CURATED`는 `sourceId`로 자체 장소를 조회해 서버의 최신 기본정보를 스냅샷으로 저장한다.
- `KAKAO_LIVE`는 자체 DB에 원본이 없으므로 추천 응답에 포함됐던 최소 표시값을 함께 보낸다.
- **확정 정보는 FK가 아닌 스냅샷이다.** 원본 장소가 변경·비노출되거나 외부 결과가 사라져도
  이미 확정된 모임 결과를 유지한다 (→ `docs/erd.md` §3).

### 🔶 `PATCH /api/rooms/{code}`

방장이 모임 예정 일시를 변경한다. 추천 결과나 장소 영업 여부를 다시 계산하지 않는다.

```jsonc
// 요청
{
  "hostToken": "550e8400-...",
  "scheduledAt": "2026-08-30T17:00:00+09:00"
}

// 응답
{
  "success": true,
  "data": { "scheduledAt": "2026-08-30T17:00:00+09:00" }
}
```

- `scheduledAt`은 선택값이다. `null`을 보내면 일정을 미정으로 되돌린다.
- API에서는 UTC 오프셋을 포함하며, DB에는 서비스 기준 시간대 `Asia/Seoul`의 `DATETIME`으로 저장한다.

---

## 5. 장소 🔶

### 🔶 `GET /api/stations/{stationName}/places`

역 주변의 자체 큐레이션 장소와 Kakao 실시간 카페를 한 응답에서 보여준다.

자체 장소가 적더라도 Kakao 실시간 후보로 화면을 보완한다. 시설 근거가 없는 장소는 제외하거나 추정하지 않고
`UNKNOWN`으로 반환하며, 승인 상태가 높은 자체 장소를 먼저 정렬한다.

```text
curated_place_station으로 자체 장소 조회
        +
Kakao 역 중심 거리순 최대 3페이지(45개) 실시간 호출
        ↓
부적합 카테고리 분류 → Kakao 장소 ID 중복 제거 → 정렬
```

Kakao 응답은 메모리에서만 병합하고 영속 저장하지 않는다. 응답 개수·페이징 방식은 프론트 화면과
혼합 DTO를 구현할 때 확정한다.

```jsonc
{
  "success": true,
  "data": {
    "station": "한양대",
    "places": [
      {
        "source": "CURATED",
        "sourceId": "42",
        "kakaoPlaceId": "26338954",
        "name": "○○스터디카페",
        "placeType": "CAFE",
        "latitude": 37.5556, "longitude": 127.0435,
        "roadAddress": "서울 성동구 ...",
        "placeUrl": "http://place.map.kakao.com/26338954",
        "facilityStatus": "PARTIAL",
        "powerLevel": "MANY",
        "seatLevel": "MEDIUM",
        "wifiStatus": "AVAILABLE",
        "reservationStatus": "UNKNOWN",
        "sizeLevel": "MEDIUM",
        "suitability": "NORMAL"
      }
    ]
  }
}
```

응답 규칙:

- `source = CURATED`: 관리자 승인된 현재 시설값을 반환한다.
- `source = KAKAO_LIVE`: 시설 다섯 값은 전부 `UNKNOWN`이다.
- `UNKNOWN`은 `NONE`·`UNAVAILABLE`과 다르며 시설 필터에서 거짓으로 취급하지 않는다.
- `facilityStatus`: `VERIFIED`, `PARTIAL`, `UNKNOWN` 중 하나의 파생 표시값이다.
- `suitability`: `NORMAL`, `DEMOTED`. `EXCLUDED`는 응답 전에 제거한다.
- 자체 장소와 Kakao 결과의 `kakaoPlaceId`가 같으면 자체 장소 한 건만 남긴다.
- 정렬 우선순위는 시설 승인 완료 CURATED → 부분 승인 CURATED → 시설 미확인 CURATED → KAKAO_LIVE다.

### 익명 신규 장소 제안·시설 제보·관리자 승인 API — V5 목표, 미구현

익명 사용자는 회원가입 없이 DB에 없는 새 카페와 알고 있는 시설값을 제안할 수 있다. 공개 요청에는
`submitterType`, 상태, 검수자 필드를 받지 않으며 서버가 `submitterType=ANONYMOUS`와 `PENDING`을 정한다.

| API | 역할 |
|---|---|
| `POST /api/place-submissions` | 익명 신규 카페·부분 시설값 제안 |
| `POST /api/places/{placeId}/facility-reports` | 기존 자체 장소의 익명 시설 수정 제보 |
| `GET /api/admin/place-submissions?status=PENDING` | 관리자 신규 장소 대기 목록 |
| `POST /api/admin/place-submissions/{id}/approve` | 신규 장소 생성 또는 기존 장소 병합 승인 |
| `POST /api/admin/place-submissions/{id}/reject` | 신규 장소 제안 반려 |
| `GET /api/admin/facility-reports?status=PENDING` | 관리자 시설 제보 대기 목록 |
| `POST /api/admin/facility-reports/{id}/approve` | 기존 장소 시설값 반영 |
| `POST /api/admin/facility-reports/{id}/reject` | 시설 제보 반려 |

`POST /api/place-submissions`는 상호·도로명주소와 시설값 하나 이상을 요구한다. 위도와 경도는 둘 다
보내거나 둘 다 생략한다. 응답은 제출 ID와 `PENDING` 상태만 반환하며 익명 제출자용 수정·삭제 토큰은
MVP에서 만들지 않는다.

신규 장소 승인 요청은 선택적으로 `existingCuratedPlaceId`를 받을 수 있다. 값이 없으면 새
`curated_place`를 만들고, 값이 있으면 관리자가 중복으로 판단한 기존 장소에 승인 시설값을 병합한다.
장소 생성·병합, 시설 현재값 반영, 제출 상태와 `resolvedCuratedPlaceId` 기록은 하나의 트랜잭션이다.

자동 수집은 내부적으로 `submitterType=SYSTEM`, `sourceType=GITHUB|BLOG|OTHER`를 사용한다. 이 값들은
공개 클라이언트가 선택하는 신뢰 등급이 아니다. 관리자 인증 방식을 정하기 전까지 위 관리자 API는 구현하지 않는다.

---

## 6. 기타

### ✅ `GET /ping`

헬스체크.

---

## 아직 없는 것 (설문 결과 반영)

| 기능 | 왜 |
|---|---|
| 투표 API | **설문 결과로 MVP 제외.** 카톡 대화가 대체한다는 판단. 피드백 보고 재도입 판단 |
| 참여 상태 표시 · 미참여 알림 | 투표 제거에 따라 함께 제외 |
| 투표 현황 실시간 반영 | 투표 제거에 따라 함께 제외 |
| 교통수단 선택 | 대중교통 고정 (설문에서 자차 언급 0건) |
| 모임 기록 · 스터디 그룹 저장 | MVP 이후 (3순위) |
