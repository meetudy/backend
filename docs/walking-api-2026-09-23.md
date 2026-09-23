# 도보 조회 API — 프론트 연결 명세

> **2026-09-23 별점 추가 확인:** 사용자 공개 HTTPS 응답으로 4점 저장→동일 UUID 5점 수정→내 점수 5 조회 모두 HTTP 200을 확인했다. placeId=40, 평가 수는 1로 유지됐다. 아래 별점 실제 쓰기 미확인 기록보다 이 확인을 우선한다. 실제 별점 1개가 남아 있으며 프론트 연동은 아직이다.

> **2026-09-23 AWS 실제 서버 확인:** 사용자 Ubuntu 터미널 출력 기준 릴리스 `a7e4389fe97d9c1c6d1b64beee921114e1b4b7de-35800961907-1` 실행, V21 success=1, 앱 계정 midpoint_app의 DB SELECT 및 place_identity INSERT/UPDATE를 확인했다. place_rating INSERT/UPDATE 부여 명령 실행 보고 이후 실제 별점 저장·수정 성공도 확인했다. 공개 HTTPS에서 강남역 목록→외부 후보 상세→도보 조회를 수행해 상세·도보 모두 HTTP 200/success=true, 도보 178초·189m·안내 2단계를 확인했다. 상세와 도보의 placeId는 null이었다. 외부 장소 이름·ID·경로 원문은 보관하지 않는다. 아래 서버 검증 미완료 문구는 이 확인 전 상태다. 프론트 연동은 남아 있다. 별점 실제 서버 검증은 상단 후속 기록을 따른다.

구현·MockMvc·실제 카카오 테스트 이후 AWS 공개 HTTPS 상세·도보 응답까지 확인했다. 아래 자동/수동 테스트의 대역 사용 범위와 실제 서버 확인을 구분한다. 프론트 연동은 아직이다.

## 요청

`GET /api/places/walking-route`

로그인·X-Anonymous-Id·요청 본문은 필요 없다. 쿼리 문자열의 한글은 URL 인코딩한다.

| 쿼리 | 규칙 |
|---|---|
| stationName | 필수. 추천 결과의 대표 역 이름 사용. 앞뒤 공백 제거 |
| placeId | 양의 정수 공통 장소 ID(place_identity.id) |
| kakaoPlaceId | 숫자로 구성된 카카오 장소 ID 문자열 |

placeId와 kakaoPlaceId 중 정확히 하나만 전달한다. 둘 다 아는 경우 placeId만 보낸다. 외부 전용 공통 ID로 조회해도 역 이름은 필요하다. 좌표는 서버가 확보하므로 클라이언트 좌표를 받지 않는다.

예: `/api/places/walking-route?stationName=강남&placeId=7`

예: `/api/places/walking-route?stationName=강남&kakaoPlaceId=123`

## 성공 200

아래는 형식 설명용 가상 응답이다.

```json
{
  "success": true,
  "data": {
    "stationName": "강남",
    "placeId": null,
    "kakaoPlaceId": "123",
    "durationSeconds": 294,
    "distanceMeters": 307,
    "steps": [
      {
        "durationSeconds": 294,
        "distanceMeters": 307,
        "guidance": "2번 출구 방향",
        "points": [[127.1, 37.1], [127.101, 37.101]]
      }
    ]
  }
}
```

- durationSeconds는 초, distanceMeters는 미터다. 분 표시 예시는 `Math.ceil(durationSeconds / 60)`으로 294초를 5분으로 표시하는 방식이며, 화면 반올림 정책은 프론트에서 정한다.
- steps는 이동 순서다. 각 points는 **[경도, 위도]** 순서이며 지도 SDK에 따라 변환한다. guidance는 없으면 null일 수 있다.
- 공통 ID 없는 외부 장소는 placeId=null, 카카오 연결 없는 자체 장소는 kakaoPlaceId=null이다. 조회로 공통 ID를 만들지 않는다.
- 출발점은 역 검색 중심점이며 특정 출구·승강장을 뜻하지 않는다. SHORTEST 요청 결과이며 모든 출구 중 최소 시간 보장은 아니다.

## 실패

| HTTP | error.code | 처리 기준 |
|---|---|---|
| 400 | INVALID_PARAMETER | 역 이름 누락/공백, 식별자 누락·중복·잘못된 형식. 입력 수정 |
| 404 | STATION_NOT_FOUND | 대표 역 이름 확인 |
| 404 | PLACE_NOT_AVAILABLE | 없는/비공개 장소. 목록 갱신 |
| 404 | PLACE_NOT_IN_SEARCH_RESULTS | 역 주변 재검색에서 외부 장소 미발견. 목록 재조회 |
| 502 | PLACE_PROVIDER_UNAVAILABLE | 외부 장소 정보 확보 실패. 재시도 안내 |
| 502 | WALKING_ROUTE_UNAVAILABLE | 경로 조회 실패 또는 장소 좌표 없음/유효하지 않음. 도보 정보 조회 불가 안내 |

```json
{"success": false, "error": {"code": "WALKING_ROUTE_UNAVAILABLE", "message": "도보 경로를 불러오지 못했다. 다시 시도해 주세요"}}
```

실패 응답에는 data·대체 시간이 없다. 상세 화면은 유지하고 도보 영역에 실패 안내와 사용자 재시도를 제공한다. 좌표 없는 자체 장소는 데이터가 보완되기 전까지 재시도해도 실패할 수 있다. 서버의 자동 재시도는 없다.

상세 GET과 도보 GET은 별개다. 도보는 선택한 장소에 요청하며 목록 전체 일괄 호출 정책은 아직 미합의다. 외부 전용 장소는 도보 호출 전에 역 주변 재검색도 수행하므로 도보 제공처의 10초 제한이 전체 HTTP 요청의 10초 보장을 의미하지 않는다.

## 검증 범위

2026-09-23 `walkingLiveCheck` 수동 실호출 검증 1개 통과. 강남역 검증 기준점(37.498095, 127.02761) 주변 실시간 카페 후보를 검색하고, 같은 ID를 실제 재검색한 뒤 SHORTEST 도보 응답을 컨트롤러까지 전달했다. HTTP 200, 108초·117m·안내 2단계, 공통 ID null을 확인했다. 식별자 누락은 400이며 공통 ID 생성은 없었다. 키와 외부 장소·경로 원문은 기록하지 않았다. 역 중심점은 테스트 고정값, DB 저장소·트랜잭션 관리자는 대역이며 보안 필터는 이 실호출 테스트에 포함하지 않았다(별도 HTTP 테스트에서 검증). 일반 test/CI에서는 제외하며 재실행은 카카오 쿼터를 사용한다.

도보 HTTP 12개 + 기존 상세 HTTP 13개 + 도보 서비스 14개 + 클라이언트 13개 = 52개 통과. MVC·보안·CORS·실제 서비스 조합을 검증했으며 DB·외부 제공처는 대역이다. GET만 공개하고 POST/PUT와 허용되지 않은 웹 Origin을 차단했다.
