# 익명 별점 API 계약 — 2026-09-23 현행 (최초 설계 9/12)

> **2026-09-22 HTTP 연결:** PUT /api/places/rating, GET /api/places/rating/me 컨트롤러와 공개 보안 경로를 연결했다. X-Anonymous-Id 헤더 필수, ApiResponse 응답, 저장·수정 모두 200이다. JSON score는 정수 1~5만 허용하며 소수(4.0 포함)·지수 표현·문자열·불리언·누락·null은 400이다. placeId도 JSON 정수만 받는다. 아래 컨트롤러 미구현 기록보다 이 절이 우선한다. AWS V21 적용·저장/수정/조회는 9/23 확인했다. 프론트 연동은 미확인이다.

## 프론트 연결용 현재 HTTP 계약

검증: 실제 MVC·보안 필터·CORS·서비스를 연결한 PlaceRatingApiTest 33개, 기존 관리자 세션 7개, CORS 3개로 총 43개 통과했다. 이 실행의 DB/카카오 호출은 대역이며 앞선 MySQL 통합 18개와 구분한다. 첫 실행의 실패 1개는 오류 응답을 바꾸는 Mockito 대역 재설정 방식 문제였고 테스트만 수정 후 통과했다. 운영 HTTP 호출·Swagger 화면·실제 프론트 연동은 이번 검증에 포함하지 않는다.

```http
PUT /api/places/rating
Content-Type: application/json
X-Anonymous-Id: 550e8400-e29b-41d4-a716-446655440000

{"kakaoPlaceId":"123456789","stationName":"강남","score":4}
```

자체 공개 장소는 `{"placeId":123,"score":4}`로 저장한다. 외부 전용 공통 ID로 저장할 때는 `{"placeId":123,"stationName":"강남","score":4}`처럼 검색 맥락도 전달한다. placeId와 kakaoPlaceId는 정확히 하나만 전달한다. 같은 UUID의 재평가는 기존 점수만 바꾼다. 저장 응답 data는 placeId, myRating, averageRating, ratingCount다.

내 점수: `GET /api/places/rating/me?placeId=123` 또는 `?kakaoPlaceId=123456789`. 같은 UUID 헤더 필수. stationName은 필요 없고 data는 `{"myRating":4}` 또는 `{"myRating":null}`이다. UUID는 응답에 포함하지 않는다.

입력 오류는 400 INVALID_PARAMETER, 없는 역은 404 STATION_NOT_FOUND, 미존재 명시적 placeId/비공개 자체 장소는 404 PLACE_NOT_AVAILABLE, 재검색 미발견은 404 PLACE_NOT_IN_SEARCH_RESULTS, 외부 실패는 502 PLACE_PROVIDER_UNAVAILABLE이다. DELETE/POST 별점 경로는 허용하지 않는다. 브라우저는 기존 CORS 허용 origin에서 PUT·X-Anonymous-Id 사전 요청을 사용할 수 있으며 인증 쿠키는 필요 없다. 운영 프론트 origin의 실제 설정은 별도 확인한다.

신규 환경에서는 배포 전 V21과 place_rating SELECT/INSERT/UPDATE, place_identity SELECT/INSERT/UPDATE, curated_place SELECT 등 필요한 런타임 권한을 준비한다. 기존 AWS는 9/23 적용·실제 쓰기 확인 기록이 있으므로 미적용으로 간주해 반복 실행하지 않는다. 이번 문서 갱신 자체는 권한 부여나 DB 적용을 실행한 것이 아니다.

역할: 구현된 저장·수정·내 점수 조회 계약. V21·JPA·서비스·HTTP 연결 완료. [저장 구조](anonymous-rating-design-2026-09-12.md)와 함께 적용한다.

## 공통 규칙

- 로그인·관리자 세션 없이 호출한다. Expo 프론트가 안전한 난수 UUID를 생성·기기에 보관한다.
- 두 API 모두 `X-Anonymous-Id` 헤더로 같은 UUID를 전달한다. URL이나 요청 본문에 중복 전달하지 않는다. 서버는 형식 검증 후 표준 UUID 문자열로 정규화한다.
- `placeId`는 공통 `place_identity.id`이며 자체 장소 행 ID가 아니다. `kakaoPlaceId`는 문자열이다. 둘 중 정확히 하나의 유효한 값을 전달한다. 두 값 모두 전달하거나 둘 다 없으면 400이다.
- 응답은 기존 `ApiResponse<T>` 형식이다. 익명 UUID는 응답에 반환하지 않는다.
- 헤더 누락·잘못된 UUID·잘못된 식별자 조합·유효하지 않은 점수는 400 `INVALID_PARAMETER`로 처리한다.
- 익명 UUID는 동일인 증명 수단이 아니다. 초기화/재설치/기기 변경으로 값이 사라지거나 다른 값을 쓰면 새 평가가 가능하다. 다른 사용자의 식별값을 공개하지 않는다.

## 1. 저장·수정

`PUT /api/places/rating`

```http
Content-Type: application/json
X-Anonymous-Id: 550e8400-e29b-41d4-a716-446655440000
```

자체 ACTIVE 장소의 공통 ID로 평가(외부 전용 공통 ID는 stationName도 필요):

```json
{ "placeId": 123, "score": 4 }
```

공통 ID가 없는 외부 후보 평가:

```json
{ "kakaoPlaceId": "123456789", "stationName": "강남", "score": 4 }
```

`score`는 필수 정수 1~5점이다. 누락·null·범위 밖·소수 점수는 거절하며 반올림/절삭해 저장하지 않는다. DB에도 `CHECK (score BETWEEN 1 AND 5)`를 적용한다.

처리 순서:

1. 헤더·요청값을 검증한다.
2. 공통 ID로 요청하면 기존 장소 식별자를 찾는다. 없는 공통 ID를 요청값 그대로 생성하지 않는다.
3. 카카오 ID로 요청하면 기존 공통 연결을 재사용하고 없으면 발급한다. 카카오 ID UNIQUE 제약으로 동시 중복 발급을 막는다. 외부 전용 대상은 stationName의 800m 재검색으로 확인한다. 같은 검색의 1분 캐시를 사용할 수 있고 쓰기 직전 DB 공개 상태는 다시 확인한다.
4. 공통 장소 ID+익명 UUID 복합키로 첫 평가는 삽입, 기존 평가는 점수만 갱신한다. 공통 ID 발급과 평가 저장은 한 트랜잭션으로 완료하여 실패한 평가 때문에 새 식별자만 남기지 않는다.
5. 해당 장소 평균·평가 수를 조회해 반환한다. 별도 집계·이력 테이블은 없다.

최초 저장·수정 모두 `200 OK`:

```json
{
  "success": true,
  "data": {
    "placeId": 123,
    "myRating": 4,
    "averageRating": 4.1,
    "ratingCount": 10
  }
}
```

평균과 개수는 예시다. 평균은 소수 첫째 자리까지 반올림한다. 같은 요청을 다시 보내도 평가 수는 늘지 않으며, 다른 점수를 보내면 같은 행을 수정한다. 동시 저장의 유일성은 DB 복합키로 보장한다. 반환된 집계는 조회 시점의 값이지 이후 다른 평가에도 고정되는 값이 아니다.

## 2. 내 점수 조회

`GET /api/places/rating/me?placeId=123`

또는 `GET /api/places/rating/me?kakaoPlaceId=123456789`.

동일한 `X-Anonymous-Id` 헤더가 필수다. 응답 `200 OK`:

```json
{ "success": true, "data": { "myRating": 4 } }
```

해당 식별값의 평가가 없으면:

```json
{ "success": true, "data": { "myRating": null } }
```

조회는 공통 ID·평가 행을 만들지 않는다. 카카오 ID에 공통 연결이 아직 없으면 내 평가도 없으므로 `myRating: null`이다. 이는 외부 장소 존재 여부를 확인했다는 뜻이 아니다. 존재하지 않는 명시적 placeId 및 비공개 자체 장소는 404 PLACE_NOT_AVAILABLE이다.

## 프론트 호출 흐름

1. 상세 정보와 도보 정보는 각각 조회한다. UUID가 있으면 내 점수 조회를 호출해 선택한 별을 표시한다.
2. UUID가 아직 없으면 내 점수 조회를 생략하고 미평가 상태로 표시한다. 화면 조회만으로 UUID를 새로 만들 필요는 없다.
3. 첫 평가 입력 시 UUID를 생성·보관한 뒤 PUT 요청한다. 이후 평가와 재시도에도 같은 UUID를 사용한다.
4. 성공 응답의 placeId를 장소 연결 정보에 반영하고 myRating·averageRating·ratingCount로 화면을 갱신한다.
5. 저장 실패 시 완료된 평가로 표시하지 않는다. 네트워크 재시도 때 UUID를 바꾸지 않는다. 빠른 연속 입력은 요청이 겹치지 않도록 처리하여 이전 요청이 뒤늦게 최종 선택을 덮지 않게 한다.

## 남은 구현 세부

- 추가된 목록 placeId로 프론트 상세·별점 연결. 자체 장소 sourceId와 공통 placeId를 혼동하지 않는다([현황](current-system-status.md)).
- Expo의 구체 UUID 생성·보관 라이브러리, 재시도·동시 갱신 UI, 웹 배포 origin의 실제 CORS 확인. 서버의 PUT·X-Anonymous-Id 허용은 구현됐다.
- 별점 입력·수정 UI. 평가 삭제 API는 이번 합의 범위에 포함하지 않는다.
# 2026-09-23 AWS 실제 저장·수정·조회 확인

사용자가 제공한 Ubuntu 터미널의 공개 HTTPS 응답 기준으로 외부 장소에 같은 익명 UUID를 사용해 최초 4점 저장(HTTP 200, 공통 placeId=40, 평균 4.0, 평가 수 1), 5점 수정(HTTP 200, 동일 placeId=40, 평균 5.0, 평가 수 1), 내 점수 조회(HTTP 200, myRating=5)를 확인했다. 실제 서버의 공통 ID 생성·별점 INSERT/UPDATE·조회가 성공했고 재평가 시 평가 수가 증가하지 않았다. V21 success=1 및 앱 계정의 권한 보완은 앞선 서버 확인에 따른다. 이전 단계의 실제 DB/배포 미완료 기록은 당시 상태다.

이 검증으로 실제 DB에 placeId=40의 별점 1개(최종 5점)가 남아 있다. 삭제하지 않았으며 익명 UUID 원문은 기록하지 않는다. 실제 동시성·모든 실패 조건·프론트 연동 검증까지 완료했다는 의미는 아니다.

<details>
<summary>9/22 구현 단계와 당시 검증</summary>

> **2026-09-22 서비스 연결 완료:** PlaceRatingService와 RatingPlaceRepository를 추가했다. 공개 자체 장소는 DB로 확인하고 외부 전용 대상은 stationName으로 재검색한 뒤 공통 ID 발급·별점 UPSERT·집계를 한 트랜잭션으로 처리한다. UUID 엄격 형식 검사/소문자 정규화, 미존재 명시적 placeId·비공개 자체 장소의 PLACE_NOT_AVAILABLE(404), 내 점수의 비생성 조회를 구현했다. 서비스/저장소 MySQL 통합 18개 + 엔티티 17개 + 외부 조회 29개 = 64개 통과. 아래 서비스 미구현 기록보다 이 절이 우선한다. 컨트롤러·HTTP 요청/소수 점수 검증·보안/CORS 연결·실제 카카오 재검색·실제 개발/AWS V21 적용은 아직 남아 있다.

## 서비스 구현 범위 — 2026-09-22

- 입력 Selection은 placeId 또는 kakaoPlaceId 중 정확히 하나를 받는다. 외부 전용 대상 저장은 stationName이 필요하며 공통 ID가 이미 있어도 재검색한다. 연결된 자체 장소가 ACTIVE이면 카카오 호출 없이 저장한다.
- 존재하지 않는 명시적 placeId와 HIDDEN/REVIEW_REQUIRED 자체 장소는 저장·내 점수 조회 모두 PLACE_NOT_AVAILABLE(404)다. 카카오 ID로 요청해도 동일한 공개 상태 검사를 한다. 연결 없는 카카오 ID의 내 점수는 null이며 새 식별자를 만들지 않는다.
- 외부 호출 동안 호출자의 트랜잭션도 중단한다(NOT_SUPPORTED). 확인 후 TransactionTemplate으로 쓰기 구간을 시작한다. 따라서 이 서비스 저장은 호출자의 기존 트랜잭션과 별개로 커밋될 수 있다.
- 쓰기 구간에서 공통 식별자→자체 장소 순으로 잠그고 공개 상태를 다시 확인한다. 새 외부 ID는 UNIQUE+UPSERT로 확보하며 별점 실패 시 함께 롤백한다. 식별자 발급·잠금 저장소는 MANDATORY로 기존 트랜잭션을 요구한다.
- 검증은 전용 임시 MySQL 8.0.46에서 최소 부모 스키마와 원본 V21로 수행했다. 서비스 동시 첫 저장 4개는 공통 ID 1개·평가 1개, 강제 SQL 실패는 신규 ID까지 롤백됐다. 외부 호출은 대역이며 호출 시 실제 DB 트랜잭션이 없는지와 외부 대기 중 상태 변경의 재검사를 확인했다. 전체 Flyway 및 운영 스키마 검증은 아니다.

> **2026-09-22 외부 평가 대상 확인 방향:** 역 주변 목록에서 선택한 외부 장소는 stationName과 kakaoPlaceId로 재검색한다는 사용자 합의에 따라 저장 시 대상 확인에 공통 조회 서비스를 사용할 예정이다. 아래 ID·score만 있는 저장 예시는 외부 대상에 필요한 검색 맥락을 추가하는 후속 API 구현에서 보완한다. 내 점수 조회 자체는 외부 재검색 없이 DB 기록을 조회하는 계약을 유지한다. 상세는 [외부 장소 조회 합의](external-place-resolution-2026-09-22.md)를 따른다.

> **2026-09-22 구현 시작:** 장소마다 동일 익명 UUID의 현재 점수 하나를 유지하고 재평가 시 수정하는 정책을 재확인했다. 방문별 평가 이력은 저장하지 않는다. V21 테이블 정의, PlaceRatingId 복합키와 PlaceRating 엔티티를 추가했다. 엔티티는 생성·수정 시 1~5점 범위를 검사하고 잘못된 수정은 기존 점수를 보존한다. 실제 DB 적용·저장/조회 API는 아직 미완료다. 엔티티가 추가됐으므로 이 버전의 앱을 기동하기 전 대상 DB에 V21 적용이 필요하다.

> **2026-09-22 저장소 추가:** 사용자 선택에 따라 JdbcTemplate의 MySQL UPSERT로 저장·수정한다. PlaceRatingRepository는 쓰기 전 엔티티 점수 검증, 복합키로 내 점수 조회, 평균(소수 첫째 자리 반올림)·평가 수 조회를 제공한다. 컴파일 및 기존 엔티티 테스트 17개 통과. 실제 MySQL SQL 실행·동시 저장 검증은 아직 미수행이며 서비스·API는 후속이다. 장소 유효성·UUID 검증 정책과 공통 ID 발급은 저장소가 아닌 후속 서비스/요청 경계에서 처리한다.

> **2026-09-22 저장소 검증 완료:** 임시 MySQL 8.0.46에서 원본 V21 적용·JPA validate 및 통합 테스트 9개, 엔티티 테스트 17개가 통과했다. 위 SQL 미검증 기록보다 이 결과가 우선한다. 검증 대상은 저장소이며 서비스·HTTP API·실제 개발/AWS DB 적용 완료를 뜻하지 않는다.

## 저장소 검증 기록 — 2026-09-22

- 기존 개발 DB와 분리한 일회용 컨테이너 `meetudy-rating-verify-20260922`, 로컬 포트 3310, 스키마 `rating_verify`에서 실행했다. 부모 place_identity는 최소 스키마를 준비하고 별점 테이블은 원본 V21 SQL로 만들었다. 전체 V1~V21 Flyway 검증은 아니다.
- 최초 저장·점수 수정·같은 요청 재전송 후 평가 수 1건 유지, 내 점수의 사용자/장소 분리, 미평가 조회의 무생성·null/0, 평균 소수 첫째 자리 반올림을 확인했다.
- 동일 장소·UUID의 동시 최초 입력 8개 모두 성공·최종 1행, 서로 다른 UUID 8개 모두 성공·최종 8행을 확인했다. 동시 요청 간 최종 점수 순서를 보장하는 테스트는 아니다.
- 엔티티 검증 실패 시 기존 점수 보존, 직접 SQL의 CHECK·외래키·부모 삭제 제한, 외부 JpaTransactionManager 트랜잭션 실패 시 새 장소 ID와 평가의 동반 롤백을 확인했다. 저장소는 실제 Spring 트랜잭션 프록시로 호출했다.
- Hibernate validate와 복합키 기반 엔티티 조회로 JDBC 저장 결과의 JPA 매핑을 확인했다.
- 첫 실행은 8/9 통과: DB의 CHECK 거절은 정상이나 테스트가 Spring 예외 종류를 잘못 예상했다. MySQL 오류 코드 3819를 검증하도록 테스트만 수정한 후 9/9 통과했다. 제품 저장소 코드 수정은 없었다.
- 재현: 동일한 전용 임시 MySQL을 준비한 뒤 `./gradlew.bat ratingDbCheck` 실행. 일반 test에서는 external 태그로 제외한다. 테스트가 정리하는 행은 고정된 rating_verify 스키마에 한정된다.


</details>
