# API 명세

*2026-08-24 작성, 2026-09-10 관리자 역할·세션·5회 실패 잠금 및 Swagger 반영. 상태 표시: ✅ 구현됨 / 🔶 설계됨(미구현)*

Base URL — 로컬 `http://localhost:8080`
Swagger — `/swagger-ui.html` · OpenAPI JSON — `/v3/api-docs`

현재 `/v3/api-docs`에는 지하철·중간지점·장소 추천·모임 생성/조회 API가 나타난다. 나머지 Room·관리자 API는 구현 전이며
이 문서의 🔶 표시는 설계 계약이다. 별도 SwaggerConfig 클래스 없이 SpringDoc 자동설정으로 UI와 JSON이 동작한다.

---

## 공통 규약

### 응답 봉투

모든 응답은 `ApiResponse<T>` 로 감싼다. 컨트롤러가 `ResponseEntity` 를 직접 반환하지 않는다.

```jsonc
// 성공
{ "success": true, "data": { ... } }

// 실패
{ "success": false, "error": { "code": "STATION_NOT_FOUND", "message": "그런 역이 없다" } }
```

**HTTP 상태코드를 제대로 쓴다.** 성공은 200/201, 실패는 400/404/500.
`success` 만 보고 판단하지 말고 상태코드도 같이 볼 것.

### 에러 코드

| code | HTTP | 뜻 |
|---|---|---|
| `STATION_NOT_FOUND` | 404 | 그런 역이 없다 |
| `INVALID_PARAMETER` | 400 | 요청 값이 올바르지 않다 |
| `INTERNAL_ERROR` | 500 | 서버 내부 오류 |
| `PLACE_PROVIDER_UNAVAILABLE` | 502 | 외부 장소 HTTP/연결 실패 또는 잘못된 좌표 응답 |
| `ROOM_NOT_FOUND` | 404 | 모임을 찾을 수 없음 |
| `ROOM_EXPIRED` | 410 | 만료 차단이 활성화된 상태에서 만료된 모임에 접근 |
| `ROOM_CREATION_UNAVAILABLE` | 503 | 저장 기간 설정 누락·오류 또는 코드 충돌 재시도 소진 |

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

### ✅ `POST /api/rooms`

제목은 공백만으로 구성할 수 없고 최대 100자다. 예상 인원은 필수이며 3명 이상으로 별도 상한은 없다.
`scheduledAt`은 생략/null 가능하며, 지정할 때 UTC 오프셋을 포함한다. 서울 시간으로 변환해 저장한다.
초대 코드는 현재 엔티티의 SecureRandom 10자리다. 코드 충돌만 새 트랜잭션으로 최대 3회 시도한다.
로컬 `app.room.storage-ttl`은 개발용 임시 1일이다. 운영은 `ROOM_STORAGE_TTL` 또는 해당 속성이 필요하다.
이 값은 기존 NOT NULL expires_at을 채우며, 팀의 링크 수명 합의가 아니다.
만료 차단·자동 삭제는 구현했지만 각각 기본 OFF다. 활성화 전 기존 개발용 만료값도 검토해야 한다.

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

### ✅ `GET /api/rooms/{code}`

없는 모임은 404. `app.room.expiration-enabled=true`이면 만료 시각 이상인 모임은 410.
기본 OFF이며, 자동 삭제된 모임은 행이 없으므로 이후 404다.
조회 응답 타입에는 hostToken 자체가 없다. 참가자 목록과 실제 개수를 DB에서 조회한다.
생성/조회 응답의 시각은 서울 UTC 오프셋(+09:00)을 포함한다.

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

## 5. 장소 추천 ✅ / 제안·관리자 API 🔶

### ✅ `GET /api/stations/{stationName}/places`

역 주변의 자체 큐레이션 장소와 Kakao 실시간 카페를 한 응답에서 보여준다.

자체 장소가 적더라도 Kakao 실시간 후보로 화면을 보완한다. 시설 근거가 없는 장소는 제외하거나 추정하지 않고
`UNKNOWN`으로 반환한다. 직선거리 800m 안에서 좌석·공간 → 콘센트·Wi-Fi → 예약 → 거리 순으로 정렬한다.
`stationName`은 역 검색 API의 대표 이름이다. 추가 반경·페이징 파라미터는 없다.

```text
curated_place_station으로 자체 장소 조회
        +
Kakao 역 중심 거리순 최대 3페이지(45개) 실시간 호출
        ↓
부적합 카테고리 분류 → Kakao 장소 ID 중복 제거 → 정렬
```

Kakao 응답은 메모리에서만 병합하고 영속 저장하지 않는다. 자체 후보와 Kakao 최대 45곳을 병합한 전체 목록을
반환한다. 제외·중복 제거로 줄 수 있고 자체 후보 때문에 45곳을 넘을 수 있다. 자동 반경 확대는 없다.

```jsonc
{
  "success": true,
  "data": {
    "station": "한양대",
    "radiusMeters": 800,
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
        "straightLineDistanceMeters": 350,
        "facilityStatus": "PARTIAL",
        "powerLevel": "MANY",
        "seatLevel": "MEDIUM",
        "wifiStatus": "AVAILABLE",
        "reservationStatus": "UNKNOWN",
        "sizeLevel": "MEDIUM",
        "suitability": "NORMAL",
        "wifiHint": "UNKNOWN"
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
- 설문 순서에 따른 단계별 비교(뒷단계가 앞단계를 뒤집지 않음):
  좌석 MANY=2/MEDIUM=1 + 규모 LARGE=2/MEDIUM=1 → 콘센트 FEW 또는 MANY=1 + Wi-Fi AVAILABLE=1 →
  예약 AVAILABLE=1 → 직선거리 오름차순. 그 외 값은 보너스 0이며 미확인을 없음으로 변환하지 않는다.
- 기존 분류 정책의 DEMOTED는 일반 후보 뒤에 둔다. 최종 동점은 source와 sourceId로 고정한다.
- 좌석/규모는 정확한 인원 수용·빈자리를 보장하지 않는다. 대화 환경·가격·집중 환경은 데이터가 없어 정렬에 미반영.
- `straightLineDistanceMeters`는 두 출처 모두 같은 Haversine 공식으로 계산하고 올림한다. 도보 거리 아님.
- `wifiHint`는 브랜드 기반 가능성으로 지점별 확인 시설이나 정렬 보너스로 쓰지 않는다.
- 빈 결과는 200과 빈 배열. 없는 역은 404. 외부 HTTP/연결 실패·잘못된 좌표는 502이며 부분 성공을 반환하지 않는다.

### 익명 신규 장소 제안·시설 제보·관리자 승인 API — 제안 접수·장소 제안 반려 구현

익명 사용자는 회원가입 없이 DB에 없는 새 카페와 알고 있는 시설값을 제안할 수 있다. 공개 요청에는
`submitterType`, 상태, 검수자 필드를 받지 않으며 서버가 `submitterType=ANONYMOUS`와 `PENDING`을 정한다.

| API | 역할 |
|---|---|
| `POST /api/place-submissions` | ✅ 익명 신규 카페·부분 시설값 제안 (201) |
| `POST /api/places/{placeId}/facility-reports` | 기존 자체 장소의 익명 시설 수정 제보 |
| `GET /api/admin/place-submissions?status=PENDING` | 관리자 신규 장소 대기 목록 |
| `POST /api/admin/place-submissions/{id}/approve` | 신규 장소 생성 또는 기존 장소 병합 승인 |
| `POST /api/admin/place-submissions/{id}/reject` | ✅ 신규 장소 제안 반려 |
| `GET /api/admin/facility-reports?status=PENDING` | 관리자 시설 제보 대기 목록 |
| `POST /api/admin/facility-reports/{id}/approve` | 기존 장소 시설값 반영 |
| `POST /api/admin/facility-reports/{id}/reject` | 시설 제보 반려 |

`POST /api/place-submissions`는 `kakaoPlaceId`, `kakaoPlaceUrl`과 시설값 최소 1개를 받는다.
ID는 1~32자리 양의 정수 문자열이며 링크는 http(s)://place.map.kakao.com/{동일 ID}만 허용한다.
링크는 서버가 HTTPS로 정규화한다. 이름·주소·좌표는 요청 DTO에 없고 저장하지 않는다.
모르는 시설은 생략/null, `UNKNOWN` 문자열은 허용하지 않는다.

```json
{
  "kakaoPlaceId": "123456",
  "kakaoPlaceUrl": "https://place.map.kakao.com/123456",
  "wifiStatus": "AVAILABLE"
}
```

시설 선택값: powerLevel=NONE/FEW/MANY, seatLevel=FEW/MEDIUM/MANY,
wifiStatus·reservationStatus=AVAILABLE/UNAVAILABLE, sizeLevel=SMALL/MEDIUM/LARGE.
응답 data는 `{"id": 40, "status": "PENDING"}`. 익명 수정·삭제 토큰은 없다.
잘못된 ID/링크·시설 미입력은 400 INVALID_PLACE_SUBMISSION, 잘못된 JSON/enum은 400 INVALID_PARAMETER.
등록된 카카오 ID는 공개 상태와 무관하게 409 PLACE_ALREADY_REGISTERED.
같은 ID의 승인 대기 제안은 여러 건 접수할 수 있다.
기존 자체 장소에 카카오 ID가 없으면 동일 장소인지 판별할 수 없다. 이름만으로 추정 병합하지 않는다.
승인과 접수가 동시에 실행되는 경우 향후 승인 처리에서 재확인·병합해야 한다.
접수는 실제 카카오 장소의 존재나 사용자 시설값의 진실성을 인증하지 않는다.
시설 수정 제보·관리자 목록/승인 API는 아직 미구현이다.

장소 제안 반려: `POST /api/admin/place-submissions/{id}/reject`, JSON `{"reason":"확인할 수 없는 시설 정보"}`.
세션 로그인과 CSRF 토큰 필요. 모든 관리자 역할 허용. reason은 공백만 불가·최대 500자이며 저장 시 양끝 공백을 제거한다.
200 ApiResponse.data는 `{"id":42,"status":"REJECTED"}`. 잘못된 입력 400 INVALID_PARAMETER,
없는 제안 404 PLACE_SUBMISSION_NOT_FOUND, 이미 승인/반려된 제안 409 PLACE_SUBMISSION_ALREADY_REVIEWED.
심사자는 세션 로그인 ID로 확인하며 요청 본문의 관리자 ID를 사용하지 않는다.
PESSIMISTIC_WRITE 조회와 상태 변경을 한 트랜잭션에서 처리한다. 향후 승인도 같은 잠금 조회를 사용해야 한다.
실제 DB 경합 검증은 아직이며, 서비스 단위 테스트는 DB 없이 권한·상태 전이·입력 경계를 검증한다.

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


## 사용자 제안용 카페 검색 (구현)

`GET /api/place-submissions/search?query=왕십리%20카페&page=1`

검색어는 앞뒤 공백 제거 후 1~100자. page는 1~3, 기본 1. 페이지당 최대 15개 카페.
응답 data: query, page, hasNext, places[]. places 항목은 kakaoPlaceId, kakaoPlaceUrl,
name, roadAddress, address(지번), registered, curatedPlaceId(미등록이면 null).
도로명주소가 비면 프론트는 지번주소를 표시한다. 3페이지에서는 hasNext=false.
등록된 장소는 ID 기준으로 표시하며 공개 상태와 무관하다. ID 없는 자체 장소는 감지하지 못한다.
등록 장소 상세/시설 수정 API는 아직 없으므로 curatedPlaceId 반환이 해당 화면 구현 완료를 뜻하지 않는다.
이름·주소는 실시간 화면 표시 전용이며 저장하지 않는다. 선택 후 기존 POST에는 ID·링크·시설만 보낸다.
검색 결과 없음은 200과 빈 places. 입력 오류 400 INVALID_PARAMETER, 외부 실패/10초 초과 502 PLACE_PROVIDER_UNAVAILABLE.
800m는 역 주변 추천 규칙이므로 이 키워드 검색에는 적용하지 않는다. DB 쓰기 없음.

## 관리자 세션 인증 (구현)

관리자 영역만 stateless 원칙의 예외다. 일반 사용자 API는 세션 인증/CSRF를 요구하지 않는다.

1. GET `/api/admin/auth/csrf`: data.headerName, data.token 반환. 세션 쿠키를 유지한다.
2. POST `/api/admin/auth/login`: Content-Type `application/x-www-form-urlencoded`, loginId/password.
   1번에서 받은 헤더 이름으로 토큰을 전송한다. 성공200 data.authenticated=true, 실패401 ADMIN_UNAUTHORIZED.
3. 로그인 후 csrf 재조회. GET `/api/admin/auth/me`: id/loginId/displayName/role 반환, 비로그인401.
4. POST `/api/admin/auth/logout`: CSRF 헤더 필수, 성공200 data.authenticated=false, 세션 폐기.

CSRF 누락/불일치403 ADMIN_FORBIDDEN. 로그인도 CSRF 검증한다. 비활성/없는 계정과 잘못된 비밀번호는 동일401.
로그인 성공 시 세션 ID 교체. 이미 로그인한 관리자가 비활성화되면 다음 보호 요청403.
비밀번호는 BCrypt 해시만 사용한다. 공개 회원가입·운영계정 자동 생성은 제공하지 않는다.
초기 시드 승인용 DISABLED 계정은 로그인할 수 없다. 실제 관리자 발급은 별도 운영 작업이다.

서버 메모리 세션: 기본 미사용 30분, ADMIN_SESSION_TIMEOUT으로 조정. 재시작 시 로그아웃.
쿠키 HttpOnly, SameSite=Lax, URL 세션 ID 사용 안 함. HTTPS 배포 시 ADMIN_SESSION_COOKIE_SECURE=true.
다른 origin의 관리자 화면은 ADMIN_CORS_ALLOWED_ORIGINS에 정확한 origin을 쉼표로 지정하고 fetch credentials:include 사용.
기본은 다른 origin 허용 없음. 일반 화면의 개발 origin 패턴으로 관리자 쿠키 접근을 허용하지 않는다.
SameSite=Lax이므로 서로 다른 site에서의 쿠키 연동은 이 설정만으로 지원하지 않는다. 동일 site 배포를 전제한다.
로그인·로그아웃은 보안 필터가 처리하며 Swagger에는 명시적으로 등록했다.

## 2026-09-10 역할 권한 보완

admin.role 컬럼(V10) 추가 승인·실제 적용 완료. REVIEWER/OPERATOR/SUPER_ADMIN, 기본 REVIEWER.
me 응답에 role 포함. 보호 요청마다 DB 현재 역할/상태를 조회하며 미등록 경로/메서드는 기본 차단.
관리자 예약 경로의 역할 행렬과 구현 여부: docs/admin-security-review-2026-09-10.md.
일반 API도 명시된 경로만 공개하므로 새 API 구현 시 보안 허용 목록을 함께 수정해야 한다.

### 관리자 로그인 실패 제한 (2026-09-10)

같은 로그인 ID로 인증 5회 실패 시 5번째 응답부터 429 ADMIN_LOGIN_LOCKED, Retry-After(초).
1~4회는401. 이후15분 동안 올바른 비밀번호도 거절한다. 차단된 요청은 잠금 연장 안 함.
인증 성공 시 실패 횟수 초기화. 마지막 실패 후15분간 시도가 없어도 누적 횟수 만료.
CSRF403·서버 내부 오류는 인증 실패 횟수에 포함하지 않는다. 없는 ID/비활성 계정도 같은 실패 규칙.
단일 서버 메모리 저장이므로 재시작하면 해제되고 여러 서버 사이 공유되지 않는다.
동시 요청 우회 방지를 위해 인증 시도를 직렬화한다. 최대10000개 ID, 만료된 항목 제거.
ID 대소문자/공백/결합문자 차이는 같은 잠금 키로 정규화한다.
계정 단위 잠금은 공격자가 타인의 로그인을 일시 차단하는 데 악용할 수도 있다.
배포 전 IP/프록시 기반 요청량 제한을 함께 적용해야 하며, 이번 기능이 그 제한을 대체하지 않는다.
