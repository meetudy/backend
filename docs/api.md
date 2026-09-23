# API 명세 — 2026-09-23 현행

> **2026-09-24 V23:** 테이블 17→13개 내부 정리. 실제 제공 중인 HTTP 경로·요청/응답 DTO·식별자 의미는 유지한다. 자체 800m 주변 검색은 현재 좌표 계산으로 전환했다. 공공 비교, 모임 hostToken/status/confirmed, content API는 유지한다. [변경 기록](schema-simplification-v23-2026-09-24.md).

현재 컨트롤러·서비스·보안 필터 기준이다. AWS 실행 확인 범위는 [현재 상태](current-system-status.md)를 따른다. 아래 접힌 과거 명세의 예약 경로는 구현된 API로 간주하지 않는다.

Base URL: 로컬 `http://localhost:8080`, AWS `https://api.djustamp.com`. Swagger `/swagger-ui.html`, OpenAPI `/v3/api-docs`. 로그인/로그아웃은 보안 필터가 처리하므로 컨트롤러 기반 Swagger에 없을 수 있다.

## 공통 규약

JSON 성공은 `{"success":true,"data":...}`, 실패는 `{"success":false,"error":{"code":"...","message":"..."}}`다. 참가자 삭제 성공은 본문 없는 204, 사진은 image/jpeg 바이트다. `/`, `/ping`과 Nginx가 직접 반환하는 오류는 업무 JSON 계약과 다르다. 특히 Nginx 429를 JSON으로 가정하지 않는다.

## 구현된 공개 API

| 메서드·경로 | 요청과 주요 계약 |
|---|---|
| GET /api/subway/stations | q 선택, 기본 빈 문자열. 대표 역 이름 검색 |
| GET /api/subway/distance | from, to 필수. 두 역 이동시간·환승 정보 |
| GET /api/midpoints | stations 필수, limit=3, minGapSeconds=480. 직접 출발역을 전달하는 확인용 계산 |
| POST /api/rooms | title(1~100자), expectedParticipantCount(3~8), scheduledAt(선택 오프셋 시각). 201, 생성 때만 hostToken 반환 |
| GET /api/rooms/{code} | 모임·참가자 조회, hostToken 미반환 |
| POST /api/rooms/with-participants | title, scheduledAt 선택, participants 3~8개({nickname,station}). 예상 인원은 배열 길이, 전체 원자적 저장, 201 |
| POST /api/rooms/{code}/participants | nickname, station. 201. 실제 최대 8명, 닉네임·역 중복 허용 |
| DELETE /api/rooms/{code}/participants/{id} | 본문 없음. 모임 소속 검사, 204. 요청자 본인 소유 검사 없음 |
| GET /api/rooms/{code}/midpoints | limit=5, minGapSeconds=480. 실제 참가자 3~8명, participantId/nickname/station으로 결과 연결 |
| GET /api/stations/{stationName}/places | 역 중심 800m 전체 병합 목록, 자동 반경 확대 없음 |
| GET /api/places/detail | placeId 또는 kakaoPlaceId 정확히 하나. 외부 전용 대상에는 stationName도 필요 |
| GET /api/places/walking-route | stationName 필수, placeId 또는 kakaoPlaceId 정확히 하나. 서버 확보 좌표로 도보 조회 |
| PUT /api/places/rating | X-Anonymous-Id 필수. 식별자 하나, 정수 score 1~5. 외부 전용 대상 stationName 필수. 저장/수정 200 |
| GET /api/places/rating/me | X-Anonymous-Id 및 식별자 하나. stationName 불필요, myRating 또는 null |
| GET /api/place-submissions/search | query 1~100자, page=1(1~3), 페이지당 최대15개. query/page/hasNext/places 반환 |
| POST /api/place-submissions | JSON 또는 multipart submission(JSON)+photos. 카카오 ID/링크·시설 최소 하나, 201 |
| GET /api/places/{placeId}/content | 공통 ID의 자체 ACTIVE 장소 설명·photoIds |
| GET /api/place-photos/{id} | APPROVED 제보·ACTIVE 장소의 사진만 JPEG로 공개 |

모임 상세 계약은 [모임](room-participant-design-2026-09-13.md)·[참가자 식별](participant-identity-2026-09-15.md), 장소 응답은 [상세](place-api-contract-2026-09-12.md)·[도보](walking-api-2026-09-23.md)·[별점](rating-api-contract-2026-09-12.md)을 따른다. 링크 보관기간은 미합의이며 만료 차단·정리는 기본 OFF다. 일괄 생성 재전송은 새 모임을 만들 수 있다.

## 장소 식별과 캐시

목록 data는 station/radiusMeters/places이며 후보는 source/sourceId/kakaoPlaceId/name/placeType/latitude/longitude/roadAddress/placeUrl/straightLineDistanceMeters/facilityStatus 및 다섯 시설값·suitability/wifiHint를 제공한다. 목록 후보에 공통 placeId를 추가했다. 자체 장소는 연결된 place_identity.id, 외부 후보는 이미 발급된 공통 ID를 반환하며 미발급이면 null이다. 기존 sourceId는 유지한다. 조회로 새 ID를 발급하지 않는다. 이 변경은 로컬 구현·테스트 완료이며 AWS 배포·프론트 연동은 아직이다.

**CURATED sourceId는 curated_place.id이고 상세·별점 placeId는 place_identity.id다.** 동일 숫자로 가정하지 않는다. 카카오 연결 후보는 kakaoPlaceId로 상세를 조회할 수 있다. 카카오 연결 없는 자체 후보도 목록의 placeId로 상세를 조회한다. KAKAO_LIVE sourceId는 카카오 ID 문자열이다.

공통 ID 없는 외부 장소를 조회만 하면 ID를 발급하지 않는다. 외부 대상은 stationName의 동일 800m·최대 3페이지 범위에서 ID를 확인한다. 로컬 최신 코드는 검색 완료 후 1분간 최대 256개 영역을 공유한다. 자체 DB 정보와 도보 응답은 이 캐시 대상이 아니다. [캐시 및 미배포 범위](kakao-nearby-cache-2026-09-23.md).

## 2026-09-23 장소 필터 범위 확정

- 프론트가 응답 전체에 콘센트 있음(powerLevel=FEW/MANY), Wi-Fi 있음(wifiStatus=AVAILABLE), 예약 가능(reservationStatus=AVAILABLE), 좌석 많음(seatLevel=MANY), 넓은 공간(sizeLevel=LARGE)을 AND로 적용한다.
- UNKNOWN은 선택 조건에서 제외하고 없음으로 바꾸지 않는다. 빈 결과는 필터 해제를 안내하며 자동 완화하지 않는다.
- placeType은 현재 CAFE. 유형·대화 가능·별도 방 확장은 요청 시 재검토한다. 예약·좌석·공간 정보는 실시간 빈자리·단체 착석을 보장하지 않는다. 프론트 구현 완료는 미확인이다.

## 제보·사진

요청은 kakaoPlaceId, 같은 ID의 kakaoPlaceUrl, powerLevel/seatLevel/wifiStatus/reservationStatus/sizeLevel 중 최소 하나, 선택 comparison 및 description이다. 모름은 생략/null이며 요청 시설 enum에 UNKNOWN을 보내지 않는다. 카카오 ID가 이미 등록돼 있어도 수정 제보를 받는다. 공통 placeId 직접 접수는 미구현이다.

```json
{"kakaoPlaceId":"123","kakaoPlaceUrl":"https://place.map.kakao.com/123","wifiStatus":"AVAILABLE","description":"직접 확인한 설명"}
```

사진은 JPEG 0~5장, 긴 변 2048px 이하, 장당 5,000,000바이트·합계 25,000,000바이트다. 프론트 축소/변환 후 서버가 재검증한다. multipart 요청 전체 상한은 26,000,000바이트, Nginx 본문 상한은 30m다. submission 파트는 application/json, photos는 반복 파일 파트다. 설명은 공백 제거 후 최대 2000 코드포인트이며 미입력은 기존 설명 유지다.

제보·사진·비교 대기 행은 같은 접수 트랜잭션으로 저장한다. **접수 커밋 후 공공데이터 비교 실패는 접수를 취소하지 않는다.** 사진은 DB MEDIUMBLOB에 보관하고 승인 전 공개하지 않는다. [사진·승인 상세](admin-approval-photo-2026-09-15.md).

## 관리자 인증·인가

| 메서드·경로 | 계약 |
|---|---|
| GET /api/admin/auth/csrf | 로그인 전 CSRF 토큰 확보. 세션 쿠키 유지 |
| POST /api/admin/auth/login | form-urlencoded loginId/password, CSRF 필요. 성공 200 |
| GET /api/admin/auth/me | 인증 관리자 정보·현재 role |
| POST /api/admin/auth/logout | 세션·CSRF, 세션 폐기 |
| GET /api/admin/place-submissions | status=PENDING, ALL/APPROVED/REJECTED 가능. page=0, size=20(최대100), 최신순 |
| GET /api/admin/place-submissions/{id} | 원본 시설/설명·근거·비교·currentPlace·반려사유 |
| POST /api/admin/place-submissions/{id}/approve | 세션·CSRF. 본문 생략 또는 name/roadAddress/latitude/longitude/sourceReference 다섯 값의 보완 본문 |
| POST /api/admin/place-submissions/{id}/reject | 세션·CSRF, reason. PENDING만 처리 |
| GET /api/admin/place-submissions/{id}/photos | 표시순 사진 ID 배열 |
| GET /api/admin/submission-photos/{id} | 관리자에게 JPEG 바이트 |

REVIEWER/OPERATOR/SUPER_ADMIN 모두 제보 조회·승인·반려 가능하다. 보호 요청마다 DB의 현재 활성 상태·역할을 확인하고 미등록 경로/메서드는 차단한다. 로그인·로그아웃·관리자 쓰기에 CSRF가 필요하다. 일반 공개 API는 관리자 세션으로 권한을 얻지 않는다. [권한·검증 범위](admin-security-review-2026-09-10.md).

승인 응답은 data={id,status:APPROVED}. 시설·설명·사진은 제보 단위로 처리하며 기본정보만 선택 보완한다. 기존 공개값은 반려로 변경하지 않는다. currentPlace는 승인 당시 스냅샷이 아닌 현재 자체 장소 정보다.

## 오류·요청량 제한

입력/상태별 전체 오류 정의는 소스 ErrorCode와 각 기능 계약을 따른다. 대표적으로 400 INVALID_PARAMETER/INVALID_PLACE_SUBMISSION, 401 ADMIN_UNAUTHORIZED, 403 ADMIN_FORBIDDEN, 404 ROOM_NOT_FOUND/STATION_NOT_FOUND/PLACE_NOT_AVAILABLE/PLACE_NOT_IN_SEARCH_RESULTS, 409 ROOM_FULL/ROOM_NOT_OPEN, 410 ROOM_EXPIRED, 429 ADMIN_LOGIN_LOCKED, 502 PLACE_PROVIDER_UNAVAILABLE/WALKING_ROUTE_UNAVAILABLE을 사용한다.

Nginx는 로그인 POST에 IP별 10r/m(burst5) 및 전체 1r/s(burst5), 제보 POST에 IP별 2r/m(burst1) 및 전체 10r/m(burst4)를 적용했다. 초과 429, 대상 외 요청은 빈 키로 제외한다. 계정별 5회 실패/15분 잠금은 별도 Spring 기능이다. [서버 검증 기록](security-rate-limits-2026-09-23.md).

## 구현하지 않은 경로와 범위

주소/GPS 보조 locations API, 참가자 수정, 모임 확정·재확정/일정 변경, 별점 삭제, 시설 제보 전용 facility-reports, 관리자 accounts/operations, 찜·서버 공유 API는 구현된 API가 아니다. 일부 관리자 경로의 역할 예약은 컨트롤러 구현을 뜻하지 않는다. 정기 알림·ERROR 알림은 내부 작업이며 공개 실행 API가 없다.

<details>
<summary>이전 설계·구현·검증 기록 (당시 상태, 현재 계약 아님)</summary>

아래 원문은 변경 경위를 보존한 이력이다. 미구현·다음 작업·현재라는 표현과 테스트 수치는 각각 기록 당시 기준이며 위 현행 계약보다 우선하지 않는다.

> **2026-09-21 AWS 테스트 서버 확인:** 사용자 제공 터미널 결과와 수신 확인에 따라 V19·V20 적용, 알림 테이블 쓰기 권한, RabbitMQ 정상 기동, 실제 Slack Webhook 수신, 알림 플래그 4개 true 및 정상 큐 소비자 1개를 확인했다. 코드의 기본값 false와 서버 설정 true는 구분한다. 최초 활성화 시각은 DB에 보존하는 정책이다. 첫 정기 20시 작업의 생성→소비→완료 기록까지의 전체 검증은 아직 남아 있다. 아래 날짜별 미적용·OFF 기록은 당시 이력이다.

> **2026-09-15 최신 구현:** 관리자 승인·DB 사진 저장·선택 설명을 구현했다. 계약·검증·남은 범위는 [승인·사진 구현 기록](admin-approval-photo-2026-09-15.md)를 우선한다. 외부 저장소는 사용하지 않는다.

> **2026-09-13 모임 설계 기준:** [모임·참가자 합의와 구현 단계](room-participant-design-2026-09-13.md)에 입력 방식·인원·닉네임·일괄 저장 원자성·검증 결과·남은 결정을 통합했다. 과거 상충하는 기록보다 이 문서를 우선한다.

> **2026-09-12 V13 적용:** 공통 장소 식별 테이블·JPA 조회 전환을 원본 DB에 적용하고 실제 검색/추천을 확인했다. 기존 API의 sourceId/curatedPlaceId 의미와 기존 카카오 ID 컬럼은 유지한다. 별점·사진 등 나머지 목표 구조는 아직 미구현이다. [검증 기록](place-identity-jpa-verification-2026-09-12.md).

# API 명세

### 2026-09-23 장소 필터 범위 확정

- 현재 MVP는 기존 시설값 다섯 항목으로 필터링한다: 콘센트 있음(`powerLevel=FEW/MANY`), Wi-Fi 있음(`wifiStatus=AVAILABLE`), 예약 가능(`reservationStatus=AVAILABLE`), 좌석 많음(`seatLevel=MANY`), 넓은 공간(`sizeLevel=LARGE`).
- 프론트가 장소 추천 응답 전체에 선택한 조건을 AND로 적용한다. `UNKNOWN`은 선택한 조건에서 제외하되 없음으로 변환하지 않는다. 결과가 없으면 필터 해제를 안내하고 조건을 자동 완화하지 않는다.
- 장소 유형은 현재 `CAFE`를 유지한다. 스터디카페·도서관 등 유형 확장, 대화 가능·별도 방 조건은 요청이 들어오면 재검토한다. 아래 과거 유형·대화 가능 목표 계약보다 이 합의를 우선한다.
- 예약 가능·좌석 많음·넓은 공간은 별도 방, 실시간 빈자리, 단체 착석을 보장하지 않는다.
- 기존 DB·응답 필드를 활용하는 합의이며 이번 결정으로 DB/API를 변경하지 않았다. 프론트 필터 구현·연동 완료를 뜻하지 않는다.

> **2026-09-23 AWS 별점 검증:** 사용자 터미널 응답 기준 최초 저장→동일 UUID 점수 수정→내 점수 조회 모두 HTTP 200. 공통 placeId=40, 4→5점 변경 후 평가 수 1 유지. [검증 기록](rating-api-contract-2026-09-12.md). 프론트 연동은 후속이다.

> **2026-09-23 AWS 실검증 완료 범위:** 사용자 터미널 기준 공개 HTTPS 상세·도보 모두 HTTP 200/success=true(178초·189m·2단계). V21 success=1 확인. 별점 실제 쓰기와 프론트 연동은 후속이며 [현재 도보 명세](walking-api-2026-09-23.md)를 따른다.

> **2026-09-23 도보 실호출 검증:** 실제 카카오 검색·재검색·도보 호출과 MockMvc 응답 연결을 확인했다(108초·117m·안내 2단계). DB는 대역이며 실행 서버 HTTP·실제 DB 종단 검증과 배포는 아직이다.

> **2026-09-23 도보 조회 구현:** `GET /api/places/walking-route` — [프론트 연결용 요청·응답·오류 명세](walking-api-2026-09-23.md). 역 이름 및 장소 식별자 하나로 조회하며 소요초·거리·안내·경로 좌표를 반환한다. HTTP 자동 검증 완료, 실제 카카오 종단 호출·배포는 아직이다.

*2026-08-24 작성, 2026-09-10 관리자 역할·세션·5회 실패 잠금 및 Swagger 반영. 상태 표시: ✅ 구현됨 / 🔶 설계됨(미구현)*

Base URL — 로컬 `http://localhost:8080`
Swagger — `/swagger-ui.html` · OpenAPI JSON — `/v3/api-docs`

현재 `/v3/api-docs`에는 지하철·중간지점·장소 추천·모임 생성/조회 API가 나타난다. 나머지 Room·관리자 API는 구현 전이며
이 문서의 🔶 표시는 설계 계약이다. 별도 SwaggerConfig 클래스 없이 SpringDoc 자동설정으로 UI와 JSON이 동작한다.

---

## 공통 규약

### 2026-09-12 사진 업로드 규격·역할 합의 (구현 예정)

- 제보당 사진은 선택 0~5장이다. 업로드 파일은 JPEG, 긴 변 최대 2,048px, 장당 최대 5MB(5,000,000바이트), 사진 파일 합계 최대 25MB(25,000,000바이트)다.
- **프론트 필수 처리:** 사진 선택 후 전송 전에 가로세로 비율을 유지해 긴 변을 최대 2,048px로 축소하고 JPEG로 변환·압축한다. 작은 사진은 확대하지 않는다. 변환 완료 파일의 실제 용량을 확인한 뒤 전송하며 원본 사진을 그대로 보내지 않는다.
- 압축 품질값만으로 용량을 보장하지 않는다. 변환 후에도 장당 상한을 넘으면 추가 압축하거나 해당 사진을 다시 선택하도록 안내한다. HEIC 등 원본 형식의 변환 실패도 사진별로 안내하며 지원 여부는 앱/웹에서 검증한다.
- **백엔드 필수 검증:** 프론트 처리 여부를 신뢰하지 않고 파일 개수·실제 바이트 수·실제 JPEG 형식/디코딩 가능 여부·가로세로 크기를 확인한다. 확장자나 요청 Content-Type만으로 판정하지 않는다. 규격 위반은 저장·접수를 완료한 것으로 처리하지 않는다.
- 원본 보관은 하지 않고 변환된 파일을 저장한다. 승인 전 파일은 비공개로 유지하며 기존 제보 단위 승인·반려 규칙을 따른다.
- 25MB는 사진 파일 바이트 합계다. 전송은 POST /api/place-submissions의 multipart/form-data로 확정했다. submission JSON 파트와 photos 파일 파트를 함께 보낸다. multipart 부가 바이트를 포함한 HTTP 요청 상한·오류 코드·저장소 제공처는 후속 구현 계약이다. [전송·실패 처리 상세](submission-photo-design-2026-09-11.md#사진-전송-계약--2026-09-12).

**2026-09-12 인원 제한 합의:** 예상 인원은 백엔드 입력 검증과 DB CHECK(expected_participant_count BETWEEN 3 AND 8)를 함께 둔다. 실제 참가자 최대 8명은 같은 모임의 추가 요청을 직렬화하여 인원 확인·저장을 한 트랜잭션에서 처리하는 방식으로 구현한다. 별도 인원 컬럼/테이블은 추가하지 않는다. 예상 인원 DB 상한은 V12 적용 완료. 참가자 단건 API의 실제 DB 동시 요청 검증·런타임 INSERT 권한 적용도 완료했다.

**장소 유형·대화 가능 목표 계약(미구현):** placeType 허용값은 CAFE/STUDY_CAFE/LIBRARY다. 통합 제보에는 submittedPlaceType과 conversationStatus를 추가한다. 제보의 conversationStatus는 AVAILABLE/UNAVAILABLE, 생략/null은 기존값 유지이며 UNKNOWN 입력은 받지 않는다. 공개 응답은 conversationStatus=UNKNOWN/AVAILABLE/UNAVAILABLE을 반환한다. 대화 가능 필터는 AVAILABLE만 포함한다. 대화 가능/불가 제보도 시설 최소 1개에 포함하지만 장소 유형·사진·설명은 시설 개수를 대신하지 않는다. 기존 카페 전용 검색·DTO·DB 제약·Java enum은 확장 예정이며 아래 현행 예시와 구분한다. 신규 승인에는 유효한 장소 유형이 필요하며 유형 미입력 시 확보 절차는 후속 설계한다.

**2026-09-11 통합 제보 목표 계약:** [통합 제보·사진 설계](submission-photo-design-2026-09-11.md)를 따른다. 신규/기존 장소 모두 place-submissions로 접수한다. 아래 기존 facility-reports API와 등록 장소 409 설명은 현행/과거 분리 계약이며, 통합 구현 전까지 현행 동작을 유지한다. 사진은 승인 시 누적하며 reviewed_at → 제보 ID → 제보 내 표시 순서 오름차순으로 반환한다. 첫 사진이 대표다. 시설·설명은 제출된 항목만 갱신하며 설명 미입력은 삭제가 아니다. 이 확장은 미구현이다.

2026-09-11 공통 장소 식별 목표 설계: [place_identity 설계](place-identity-design-2026-09-11.md). DB/JPA 미적용이며 기존 source/sourceId 응답 의미는 유지한다. 공통 ID의 API 노출·평가/제보 연결은 다음 계약에서 확정한다.

### 오픈소스 라이선스 화면

프론트가 실제 사용한 라이브러리의 라이선스·저작권 고지 등 필요한 내용을 앱에 포함해 표시한다. 별도 백엔드 API·DB는 두지 않는다. 라이브러리 이름만 나열하는 것으로 필요한 고지를 모두 대체한다고 가정하지 않는다.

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

### 2026-09-12 참가자 입력 방식 후속 합의

- 대리 입력은 한 사람이 전원의 닉네임·출발역을 작성하는 방식이며, 초대 입력은 링크를 받은 사람이 각자 작성하는 방식이다.
- 대리 입력으로 생성한 모임도 링크를 받은 사람이 참가자를 추가할 수 있다. 생성 방식 때문에 추가 참여를 막지 않는다.
- 같은 모임의 닉네임 중복을 허용하며 참가자 ID로 구분한다. 예상 인원을 넘어도 실제 총 8명 이내에서 추가를 허용한다.
- 확정 후 참가자 변경 정책은 이번 합의로 확정하지 않았다. 별도 논의가 필요하다.
- 초대 방식은 모임 생성 후 단건 추가, 대리 입력은 모임 생성과 참가자 전원을 한 요청·한 트랜잭션으로 저장하는 것으로 합의했다. 일괄 API 경로 `/api/rooms/with-participants`는 추천안이며 아직 미구현이다.

### 2026-09-11 화면 계약 — 홈·참여 방식·모임 정보

- 홈의 새 모임 만들기는 항상 빈 입력으로 시작한다. 홈과 참여 방식 선택에서는 API를 호출하지 않는다.
- 작성 흐름을 나가면 저장 전 입력은 버리고, 다시 만들 때 이어 작성하지 않는다. 생성 완료된 모임의 서버 보관·만료 정책과는 별개다.
- 초대 방식: 모임 이름·예상 인원(3~8명) 입력 → POST /api/rooms 성공 → 코드 공유. 참가자는 이후 각자 닉네임·출발역을 입력한다.
- 대리 입력: 모임 이름·닉네임 3~8개 입력 → 출발역 화면으로 이동. 닉네임 칸 수를 expectedParticipantCount로 사용한다.
- 대리 입력은 출발역 화면에서도 임시 보관하고, 입력한 전원의 출발역을 채운 뒤 다음 버튼을 누르면 저장한다. 상세 계약은 아래 출발 위치 화면을 따른다.
- 닉네임은 모임 안에서도 중복 가능하며 참가자 ID로 구분한다. 8명일 때 추가 버튼을 비활성화하며, 서버에서도 최대 인원을 검증해야 한다.
- 참여 방식별 DB 컬럼은 추가하지 않는다. 후속 합의에 따라 대리 입력은 모임과 참가자 전원을 함께 저장하는 별도 일괄 생성 API를 준비한다.
- **구현 차이:** 모임 생성의 예상 인원 3~8명 검증과 V12 DB CHECK는 적용 완료했다. 참가자 단건 추가의 실제 최대 8명 검증·잠금은 실제 DB 동시 요청 검증까지 완료했다.

### 2026-09-11 화면 계약 — 대리 입력 출발 위치

- 앞 화면의 닉네임 3~8개 각각에 지원 출발역 하나를 선택한다. 같은 출발역을 여러 참가자가 선택할 수 있다.
- 입력한 전원의 출발역이 있어야 다음 버튼을 활성화한다. 4명을 작성했다면 3명만 입력한 상태로 추천하지 않는다.
- 다음 버튼에서 모임과 참가자 저장을 시작하고, 전원 저장 성공 후 모임 기준 추천을 요청하여 후보 지역 화면으로 이동한다.
- 저장 전에는 임시 입력이며 작성 흐름 이탈 시 폐기한다. 저장 완료된 모임의 수명은 별도 정책이다.
- 역 값은 역 검색 API의 대표 이름을 사용한다. 주소·현재 위치도 최종적으로 지원 역 하나를 선택하며, 참가자에는 역 이름만 저장한다.
- 이 전원 입력 조건은 대리 입력 화면의 조건이다. 초대 방식의 실제 참가자 3명부터 추천 가능 규칙을 변경하지 않는다.
- **구현 예정:** 현재 생성 API는 참가자를 함께 저장하지 않는다. 대리 입력은 모임 생성과 참가자 전원 저장을 하나의 요청·트랜잭션으로 묶는 것으로 합의했으며 일괄 API는 후속 구현한다. 부분 저장 실패·재시도·중복 제출을 처리하며, 일부만 저장된 상태를 완료로 간주해 추천하지 않는다.
- 추천 화면의 정렬·후보 수는 아래 모임 추천 API의 2026-09-11 계약을 따른다.

설문 결과로 **투표 기능은 제외**됐다. 흐름은 `링크 공유 → 참가자 입력 → 추천 → 확정` 이다.

```
POST /api/rooms                       모임 생성 → code, hostToken 수령
POST /api/rooms/{code}/participants   참가자 입력 (대리 입력 포함)
GET  /api/rooms/{code}/midpoints      중간지점 추천
GET  /api/stations/{stationName}/places      장소 후보 확인
장소 하나 공유                       프론트에서 장소명·링크 공유 (확정 API 없음)
PATCH /api/rooms/{code}               과거 목표: 일시 수정 필요 여부 재검토, 미구현
GET  /api/rooms/{code}                모임·참가자 조회
```

**역 이름이 URL 에 등장하지 않는다.** 참가자를 방에 저장하므로 이후 조회는 방 코드로만 한다.

### ✅ `POST /api/rooms`

제목은 공백만으로 구성할 수 없고 최대 100자다. 예상 인원 계약은 필수 3~8명이다(2026-09-11 합의). 서비스는 3~8명 범위를 검사하고 범위 밖 요청은 400 INVALID_PARAMETER로 거절한다. V12 CHECK 제약도 실제 DB에 적용했다(2026-09-12).
`scheduledAt`은 생략/null 가능하며, 지정할 때 UTC 오프셋을 포함한다. 서울 시간으로 변환해 저장한다.
초대 코드는 SecureRandom으로 생성하는 고정 6자리 대문자·숫자다. 혼동 문자 0/O/1/I를 제외한 `23456789ABCDEFGHJKLMNPQRSTUVWXYZ` 32종을 사용한다(32^6 = 1,073,741,824개). 일반 생성과 대리 입력 일괄 생성에 동일하게 적용한다. DB UNIQUE 충돌만 새 트랜잭션으로 최대 3회 시도하고 소진 시 503 ROOM_CREATION_UNAVAILABLE을 반환한다.
사용자는 코드를 직접 입력하고 기존 `GET /api/rooms/{code}`로 모임을 조회한다. 프론트 신규 입력칸은 대문자·숫자 6자리로 구성한다. 성공하면 참가자 입력으로 이동하고 없는 코드는 404 ROOM_NOT_FOUND를 안내한다. 별도 코드 확인 API는 추가하지 않는다.
기존 10자리 코드와 링크는 보존한다. 서버는 기존 코드에 길이 6 제한이나 일괄 대문자 변환을 적용하지 않는다. DB code VARCHAR(16)과 hostToken은 유지하며 기존 데이터 변경·마이그레이션은 없다. 코드 조회 시도 제한은 아직 미구현이다.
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
    "code": "A7BC9D",              // 직접 입력·초대 링크용 6자리 코드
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
    "code": "A7BC9D",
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

### ✅ `POST /api/rooms/{code}/participants`

**대리 입력을 지원한다.** 전원이 접속해야 하면 이탈 위험이 커서, 한 사람이
여러 명을 대신 넣을 수 있다. 그래서 "누가 넣었는지"는 기록하지 않는다.

```jsonc
// 요청
{ "nickname": "민수", "station": "강남" }

// 응답 201
{ "success": true, "data": { "id": 1, "nickname": "민수", "station": "강남" } }
```

- `station` 은 `/api/subway/stations` 가 준 값이어야 한다. 없는 역이면 `404 STATION_NOT_FOUND`
- nickname은 양끝 공백을 제거한 뒤 1~30자(유니코드 코드 포인트 기준). 공백만 있거나 필수값이 없으면 `400 INVALID_PARAMETER`.
- 같은 모임에서 닉네임·출발역 모두 중복 가능. ID로 구분하며 V15에서 닉네임 UNIQUE를 제거했다. DUPLICATE_NICKNAME은 더 이상 반환하지 않는다.
- 실제 참가자는 최대 8명. 초과 요청은 `409 ROOM_FULL`. 예상 인원 초과는 실제 8명 안에서 허용한다.
- 같은 모임 행의 PESSIMISTIC_WRITE 잠금 획득 후 인원 확인·저장을 단건 전용 새 트랜잭션으로 처리한다. 향후 일괄 저장 구현에서 이 단건 메서드를 반복 호출하면 원자성이 깨지므로 재사용하지 않는다.
- 현재 OPEN 모임에만 추가 가능하며 다른 상태는 `409 ROOM_NOT_OPEN`. 확정 후 편집 정책이 정해질 때까지의 구현 제한이다.
- 없는 모임 `404 ROOM_NOT_FOUND`, 만료 차단 설정 ON에서 만료 모임 `410 ROOM_EXPIRED`. 로그인·CSRF·hostToken 불필요.
- 2026-09-13: 단위/MVC 및 기존 모임·보안 테스트 33개 통과. 런타임 participant INSERT 권한 적용 및 실제 API 동시 요청 검증 완료. 7명+2요청은 201/409 각 1건, 빈 방+12요청은 201 8건/409 4건, 같은 닉네임 2요청은 201/400 각 1건. 검증용 모임 3개·참가자 17개는 정리했다. 권한 스크립트: `scripts/update-runtime-participant-grants.ps1`.

### ✅ `DELETE /api/rooms/{code}/participants/{id}`

잘못 넣은 참가자 삭제. 성공은 본문 없는 `204`이며 ApiResponse 성공 봉투도 반환하지 않는다. 오류는 기존 ApiResponse 봉투를 유지한다.
- 링크를 아는 사람은 삭제 가능. 로그인·hostToken·CSRF 불필요.
- 같은 모임 행의 잠금을 획득하고 모임 소속을 확인한 뒤 삭제한다. 추가와 같은 잠금 순서를 사용한다.
- 다른 모임 소속 또는 없는 참가자(이미 삭제됨 포함)는 `404 PARTICIPANT_NOT_FOUND`. 없는 모임은 `404 ROOM_NOT_FOUND`, 잘못된 id는 `400 INVALID_PARAMETER`.
- 만료 차단 ON에서 만료 모임은 `410 ROOM_EXPIRED`. 확정 후 편집 정책 미정으로 현재 OPEN만 허용하며 다른 상태는 `409 ROOM_NOT_OPEN`.
- 삭제 후 3명 미만이 되어도 허용한다. 모임과 예상 인원은 유지하며 3명 하한은 추천 조건이다.
- 2026-09-13: 모임/보안 테스트 41개 통과. 런타임 participant DELETE 권한 적용 및 실제 본문 없는 204·다른 모임/반복 삭제 404 확인. 삭제 후 실제 인원 3→2, 예상 인원 3 유지 확인. 검증용 모임 2개와 참가자는 정리했다. 권한 스크립트: `scripts/update-runtime-participant-grants.ps1`.

### ✅ `GET /api/rooms/{code}/midpoints`

### 2026-09-23 후보역 지도 핀 좌표 — 추가 예정
- 모임 추천은 기본 후보 5개이며 limit은 1~20이다. 조건에 따라 부족하면 반환된 후보만 표시한다.
- 각 `data.candidates` 항목에 숫자형 `latitude`(위도), `longitude`(경도)를 추가할 예정이다. 현재 응답에는 두 필드가 없으므로 백엔드 구현·배포 전에는 사용할 수 없다.
- 좌표는 기존 StationSearchCenter의 논리적 역별 노드 평균 중심점을 재사용한다. 특정 출입구 위치가 아니며 장소 좌표와 구분한다. 새 DB 컬럼·별도 좌표 조회 API는 필요 없다.
- 프론트는 각 후보의 station·rank·좌표로 지도 핀을 표시한다. 재정렬해도 원래 rank와 좌표의 연결을 유지한다.


방에 저장된 참가자로 중간지점을 계산한다. 모임 전용 응답으로 참가자 ID·닉네임·출발역을 제공한다. 확인용 GET /api/midpoints의 응답은 유지한다.

| 파라미터 | 필수 | 기본 |
|---|---|---|
| `limit` | ✕ | `5` |
| `minGapSeconds` | ✕ | `480` |

- 참가자가 3명 미만이면 `400 NOT_ENOUGH_PARTICIPANTS`.
- 모임 코드로 공개 조회한다. 없는 모임은 `404 ROOM_NOT_FOUND`, 만료 차단 ON에서 만료 모임은 `410 ROOM_EXPIRED`. limit 1~20, minGapSeconds 0 이상이며 범위·형식 오류는 400이다.
- 참가자 ID 오름차순으로 읽은 출발역 목록을 계산한다. 같은 출발역도 인원수만큼 유지한다. 읽은 시점의 목록으로 계산하며 결과·확정 상태를 변경하지 않는다. 확정 상태도 조회 가능하다.
- 2026-09-13: 모임/보안 테스트 45개 통과. 실제 3명 기본 후보 5개, 8명(중복 출발역 포함) 사용자 지정 옵션 결과가 GET /api/midpoints와 일치. 2명은 400 확인. 검증용 모임·참가자 정리 완료.

**2026-09-11 후보 지역 화면 계약 (모임 추천 API 구현 완료, 프론트 동작은 별도):**

- 화면은 후보 5개를 요청한다. 모임 추천 API의 기본 limit은 5로 설계한다. 후보 간 간격 등 선정 조건으로 결과가 부족하면 반환된 후보만 표시하며, 5개를 채우려고 조건을 자동 완화하지 않는다.
- 최초에는 엔진 추천순으로 표시한다. 평균 이동시간/이동 편차 버튼은 반환된 후보 안에서만 재정렬하며 전체 역에서 후보를 다시 선정하지 않는다.
- 평균 이동시간은 totalSeconds / 실제 참가자 수, 이동 편차는 spreadSeconds(최장 시간 - 최단 시간)다. 각각 오름차순, 동점이면 원래 rank 순을 유지한다. 표시용으로 반올림한 분 대신 원래 초 단위 값으로 비교한다.
- 정렬은 프론트에서 수행하며 별도 API 호출이나 DB 저장이 없다. 추천 배지는 표시 순서와 무관하게 원래 rank=1 후보에 유지한다.
- 위 시간은 지하철 구간 기준이며 아직 선택하지 않은 장소까지의 도보시간을 포함하지 않는다.
- 확인용 GET /api/midpoints의 기본 limit은 3이며 명시적 limit=5를 지원한다. 모임 추천 GET /api/rooms/{code}/midpoints의 기본 limit은 5다.

`expectedParticipantCount`는 진행률 표시용이며 추천 실행 조건이 아니다. 예상 인원을 채웠더라도 실제 참가자가
3명 미만이면 추천할 수 없고, 예상 인원을 초과한 참가자 입력은 실제 총 8명 이내에서 허용한다. 모임 추천의 입력 범위는 실제 참가자 3~8명이다.

### 제외 — `PUT /api/rooms/{code}/confirmation` (과거 설계)

**2026-09-14:** 확정·재확정은 구현 범위에서 제외했다. 선택한 장소 하나의 이름·링크 공유는 프론트에서 처리한다. 공유 전용 API나 DB 저장은 없다. 아래는 과거 계약이며 호출 가능한 API가 아니다. 기존 DB 컬럼·엔티티·조회 호환 필드는 유지한다.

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
Kakao 역 중심 거리순 최대 3페이지(45개) 검색 — 같은 조건은 완료 후 1분 메모리 캐시 공유
        ↓
부적합 카테고리 분류 → Kakao 장소 ID 중복 제거 → 정렬
```

Kakao 응답은 메모리에서만 병합하고 영속 저장하지 않는다. 자체 후보와 Kakao 최대 45곳을 병합한 전체 목록을
반환한다. 제외·중복 제거로 줄 수 있고 자체 후보 때문에 45곳을 넘을 수 있다. 자동 반경 확대는 없다.

2026-09-23: 목록·외부 장소 상세·도보의 장소 확인·별점 저장은 좌표와 반경이 같은 검색 결과를 완료 후 1분간 공유한다(최대 256개 영역). 자체 정보·승인 상태·별점은 계속 DB에서 읽는다. 키워드 검색과 도보 경로 자체는 캐시하지 않는다. 로컬 구현·검증 완료, AWS 캐시 배포는 미수행. [캐시 계약](kakao-nearby-cache-2026-09-23.md) 참조.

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
- `UNKNOWN`은 `NONE`·`UNAVAILABLE`과 다르다. 전체 목록에는 포함하지만, 선택한 시설이 확인되어야 하는 필터 결과에는 포함하지 않는다. 시설 없음으로 표시하거나 저장값을 변환하지 않는다.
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

#### 2026-09-23 장소 목록 화면 — 프론트 필터 연결 계약

### 2026-09-23 선택한 스터디 장소 지도 핀 — 기존 응답 사용
- 사용자가 화면에서 최종 선택한 장소는 장소 목록의 `data.places` 각 항목에 있는 `latitude`·`longitude`, 또는 장소 상세의 `data.latitude`·`data.longitude`로 핀을 표시할 수 있다. 두 필드는 숫자형이며 이미 구현돼 있다.
- 후보역 중심점 대신 선택한 장소 자체 좌표를 사용한다. 위도와 경도를 바꾸지 않고 지도 SDK가 요구하는 형식에 맞춰 전달한다.
- 상세에서 좌표가 null이거나 응답에 없으면 핀을 표시하지 않고 위치 정보 없음으로 안내한다. 0,0 또는 역 좌표로 대체하지 않는다.
- 여기서 최종 선택은 프론트 화면 상태다. 서버 확정·재확정 API, 확정 결과 저장이나 공유 전용 API를 추가하지 않는다.


- **백엔드:** 선택한 역의 직선거리 800m 이내 후보를 기존 병합·제외·정렬 규칙에 따라 한 번에 반환한다. 여기서 전체는 API가 반환한 후보 전체이며, 주변 모든 업소의 완전한 수집을 뜻하지 않는다.
- **최초 표시:** 프론트는 시설 필터를 선택하지 않은 상태로 반환된 전체 목록을 표시한다. 시설 미확인 장소도 포함한다.
- **프론트 필터:** 아래 다섯 필터를 응답의 `data.places` 목록에 적용한다. 필터 변경만으로 API를 다시 호출하지 않으며, 현재 API에 시설 필터 요청 파라미터를 추가하지 않는다.
- **복수 선택:** 선택한 조건을 모두 만족하는 장소만 표시한다(AND). 필터 후에도 서버가 반환한 상대 순서를 유지한다.
- **전체 버튼:** 선택한 필터를 모두 해제하고 원래 응답 목록을 다시 표시한다.
- **미확인:** 선택한 조건의 값이 UNKNOWN이면 해당 필터 결과에서는 제외한다. 전체 목록에서는 미확인으로 표시하며, 없음/불가로 단정하지 않는다. wifiHint 같은 추정 정보도 확인값을 대체하지 않는다.
- **빈 결과:** 조건에 맞는 장소가 없음을 안내하고 필터 해제 동작을 제공한다. 자동 반경 확대나 조건 완화는 하지 않는다.
- **확장 범위:** 현재 장소 유형은 CAFE다. 대화 가능·별도 방·장소 유형 필터는 제공하지 않으며 요청이 들어오면 추가를 검토한다. 이 절은 연동 계약이며 프론트 구현 완료를 뜻하지 않는다.

| 화면 필터 | 응답 필드 | 포함 조건 |
|---|---|---|
| 콘센트 있음 | `powerLevel` | `FEW` 또는 `MANY` |
| Wi-Fi 있음 | `wifiStatus` | `AVAILABLE` |
| 예약 가능 | `reservationStatus` | `AVAILABLE` |
| 좌석 많음 | `seatLevel` | `MANY` |
| 넓은 공간 | `sizeLevel` | `LARGE` |

좌석 많음과 넓은 공간은 별도 필터다. 좌석·공간·예약 여부로 별도 방, 실시간 빈자리 또는 일행의 단체 착석 가능 여부를 추정하지 않는다. `facilityStatus=VERIFIED`를 공통 필수 조건으로 걸지 않는다. 일부 시설만 확인된 `PARTIAL` 장소도 선택된 조건을 만족하면 포함한다. `wifiHint`는 필터에 사용하지 않는다.

**연결 예시:** ‘콘센트 있음’과 ‘Wi-Fi 있음’을 선택하면 `(powerLevel === 'FEW' || powerLevel === 'MANY') && wifiStatus === 'AVAILABLE'`인 장소만 표시한다. 예약·좌석·공간 값은 선택하지 않았으므로 검사하지 않는다. 시설값이 모두 `UNKNOWN`인 `KAKAO_LIVE` 후보는 필터를 하나라도 선택하면 제외되고, 전체 해제하면 다시 표시된다. 원본 응답 목록을 보존하고 선택 조건으로 표시 목록을 다시 계산한다.

#### 2026-09-11 장소 상세 화면 — 지도 연동 계약 (구현 예정)

- 목록의 상세보기는 외부 지도 페이지 대신 서비스 내부 장소 상세 화면으로 이동한다. 선택한 장소의 source/sourceId와 후보 역을 전달한다. 장소 공통 식별 규칙 및 상세 조회 경로는 후속 확정한다.
- **백엔드:** 상세 응답에 name(장소명), roadAddress(도로명주소), latitude(위도), longitude(경도)를 제공한다. 현재 목록 응답과 같은 필드명을 사용하며 좌표는 숫자로 반환한다. 값은 자체 장소 또는 외부 조회 결과에서 구성한다.
- **프론트:** 지도 SDK로 상세 화면 상단에 지도를 표시한다. 반환된 위도·경도를 중심으로 장소 핀을 표시하고, 장소명·주소를 화면에 출력한다. 백엔드가 지도 이미지를 생성하거나 전달하는 계약은 아니다.
- 여기서 백엔드의 책임은 보유·조회한 장소명·주소·좌표의 반환이다. 주소를 좌표로 바꾸는 지오코딩 또는 좌표를 주소로 바꾸는 역지오코딩을 매 상세 요청마다 실행한다는 뜻은 아니다.
- roadAddress가 없으면 주소 미제공으로 표시한다. 좌표가 없으면 임의 좌표나 0,0으로 대체하지 않고 지도 위치를 표시할 수 없음을 안내한다. 좌표는 위도·경도가 함께 있어야 한다.
- **도보 경로와 구분:** 이 계약은 장소 핀 표시다. 위도·경도만으로 실제 보행 경로를 만들지 않는다. 실제 도보 경로·시간은 별도 제공처 및 API 계약이 필요하며 이 응답의 구현 완료 항목으로 간주하지 않는다.
- **현재 상태:** 장소 목록에는 위 필드가 이미 있지만 장소 상세 조회 API는 아직 없다. 사진·설명·별점 등 상세 응답의 나머지 항목과 확정 버튼 동작은 별도 검토한다.

#### 2026-09-11 익명 별점 — 시안 보완 필요

- 익명 별점 기능은 포함한다. 제공된 시안에는 평균 별점 표시만 보이며 입력·수정 UI는 확인되지 않는다.
- 별점 입력·수정은 시안에 추가로 필요한 요소로 기록한다. 버튼 위치·문구·입력 단위·수정 흐름은 아직 확정하지 않는다.
- 장소 제보 화면에도 별점 입력 항목은 없으므로 제보가 평가를 겸한다고 가정하지 않는다. 이번 화면 검토에서는 별점 UI 결정을 보류하고 장소 제보 화면을 먼저 검토한다.

#### 2026-09-11 개인 찜 — 프론트 기기 내 저장 계약

- 로그인·회원 테이블 없이 현재 기기/브라우저의 앱 저장 공간에 개인 찜을 보관한다. 구체적인 저장 기술은 프론트가 선택한다.
- 하트를 누르면 찜을 저장하고, 다시 누르면 해제한다. 목록과 상세에서 같은 장소의 하트 상태를 일치시킨다.
- 찜 등록·해제·상태 조회는 프론트에서 처리한다. 별도의 백엔드 찜 API나 찜 테이블을 추가하지 않는다.
- 앱을 다시 열어도 저장 데이터가 남아 있으면 찜을 유지한다. 모임 작성 중 임시 입력 폐기와 개인 찜 보관은 별개다.
- 다른 기기/브라우저와 동기화하지 않으며, 앱 데이터나 브라우저 저장 공간을 삭제하면 찜이 사라질 수 있다.
- 저장할 장소 식별 규칙은 KAKAO_LIVE에서 CURATED로 전환되는 같은 장소도 고려해 후속 확정한다. 저장하는 표시 데이터의 범위도 출처별 조건을 확인한 뒤 정한다.
- 찜한 장소를 모아 보는 화면과 이동 경로는 아직 미확정이다. 이 절은 합의된 동작 계약이며 프론트 구현 완료를 뜻하지 않는다.

#### 2026-09-11 장소 상세 — 승인 정보 공개 계약 (구현 예정)

- 사진·상세설명·시설은 제보 한 건으로 묶어 관리자가 일괄 승인 또는 반려한다. 사진별 부분 승인 기능은 두지 않는다.
- 공개 목록·상세에는 승인된 내용만 제공한다. 대기·반려 제보의 사진·설명·시설값은 공개 응답에 포함하지 않는다.
- 기존 장소의 수정 제보는 검수 중에도 기존 승인 정보를 유지한다. 반려는 기존 공개 정보를 변경하지 않는다. 승인 시에는 제출된 변경 항목을 반영하며, 미제출 항목으로 기존 정보를 지우지 않는다.
- 합의된 표시 방식: 승인 시각·제보 ID·제보 내 업로드 표시순으로 사진을 누적하고 첫 사진을 대표 이미지로 사용한다. 제보당 최대 5장이다. 사진이 없으면 기본 이미지, 설명이 없으면 등록된 설명 없음, 시설 미확인은 UNKNOWN으로 표시한다.
- 현재 사진 저장·공개 응답 및 설명/대화 가능 확장, 승인 API는 미구현이다. 기존 반려 API 구현이 이 확장 전체의 완료를 뜻하지 않는다.

#### 2026-09-11 장소 상세 — 출입구 자동 선택과 실제 도보 (목표 계약)

- 사용자는 후보 역과 장소를 선택하며 출입구는 서버가 자동 선택한다. 실제 보행 경로의 거리·시간을 제공하는 방향으로 설계한다.
- **추천안:** 사용 가능한 출입구별 실제 보행 경로를 비교해 도보시간이 가장 짧은 출입구를 선택한다. 단순 직선거리 최단을 실제 보행 최단으로 간주하지 않는다. 출입구 후보 범위·동점 기준·일부 경로 조회 실패 처리는 제공처 확인 후 확정한다.
- **백엔드 목표 응답:** 선택한 출입구 번호/표시명·좌표, 도보 소요초·거리(m), 경로 좌표. 정확한 필드명·좌표 순서·경로 형식과 조회 API 경로는 제공처 선정 후 확정한다.
- **프론트 목표 동작:** 선택한 출입구 기준의 도보시간임을 표시하고 지도에 출입구·장소·보행 경로를 그린다. 경로 조회 실패 시 임의 시간이나 직선 경로로 대체하지 않고 안내·재시도를 제공하는 안을 권장한다.
- 이 시간은 출입구에서 장소까지의 보행 구간이며 승강장에서 출입구까지의 역내 이동시간을 포함하지 않는다.
- **선행 확인/미구현:** 출입구 좌표 데이터, 보행 길찾기 제공처·호출 비용·사용 조건을 확인해야 한다. 상세에서 선택한 장소만 조회하는 방식은 호출량 절감을 위한 추천안이며, 목록 카드의 도보시간 제공 방식은 아직 확정하지 않았다.

### 익명 신규 장소 제안·시설 제보·관리자 승인 API — 제안 접수·장소 제안 반려 구현

#### 2026-09-11 장소 제보 화면 입력 계약

| 입력 | 필수 여부 | 계약 |
|---|---|---|
| 장소 선택 | 필수 | 검색 결과에서 대상 장소 하나를 선택한다. 장소 ID·링크로 연결한다. |
| 시설 | 필수 | 알고 있는 시설을 최소 1개 제출한다. 모르는 항목은 생략하며 없음/불가 응답도 유효한 시설 제보다. |
| 사진 | 선택 | 미첨부 접수 가능. 첨부 시 제보 한 건당 최대 5장이다. |
| 상세설명 | 선택 | 미입력 접수 가능. 사용자가 직접 작성한 설명을 제보한다. |

- 사진·설명을 모두 생략해도 장소 선택과 시설 최소 1개 조건을 충족하면 접수할 수 있다. 사진이나 설명만으로 시설 필수 조건을 대신하지 않는다.
- 프론트는 입력 조건을 확인하고 제출하며 서버도 같은 필수·개수 조건을 검증한다. 사진 규격은 상단 합의, 업로드는 submission JSON과 photos 파일을 한 번에 보내는 multipart 방식이다. 설명 길이·submission 내부 세부 필드·저장소 제공처는 후속이다.
- 선택한 카카오 장소명·주소는 화면 표시와 comparison의 요청 내 비교에만 사용한다. 제보 원본에 자동 채워 저장하지 않는다. 독립적으로 확보한 공공데이터 후보와 메모리에서 비교하며 카카오 값을 외부 서비스 검색어로 전송하는 계약이 아니다.
- 접수 성공 후 감사 화면으로 이동한다. 공공데이터 미일치/조회 실패는 접수 자체의 실패와 구분하고 기존 201/PENDING 계약을 유지한다. 자동 비교 성공도 관리자 승인이나 공개를 뜻하지 않는다.
- **현재 구현과 차이:** 장소 ID·링크·시설 접수 및 comparison 비교는 구현됨. 선택 사진 최대 5장·선택 상세설명·대화 가능 등 추가 시설은 확장 예정이다. 기존 검색은 카페 대상이며 장소 유형 확대는 별도 구현이 필요하다.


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

2026-09-11: 선택값 `comparison: {"name":"선택한 상호", "roadAddress":"선택한 도로명주소"}` 추가.
프론트가 선택한 검색 결과를 이번 요청의 비교 힌트로 전달한다. 이 값은 미검증이며 카카오 ID와의 실제 연결을 인증하지 않는다.
상호/주소는 엔티티·로그·큐에 보관하지 않는다. 시설과 ID/링크만 원본에 저장한다.
comparison 미입력/공백/상호200자 초과/주소300자 초과, 서버 검색 지역 미설정은 접수 후 NEEDS_REVIEW.
접수+조회 WAITING 기록을 먼저 커밋하고 외부 조회, 마지막에 별도 트랜잭션으로 조회 결과를 저장한다.
정상 일치 MATCHED, 미일치/복수 후보 NEEDS_REVIEW, 외부 오류/불완전 수집/시간 초과 FAILED.
조회 실패에도 201/PENDING을 반환한다. 최초 접수 저장 실패는 성공 응답을 반환하지 않는다.
결과 DB 저장 자체가 실패하면 WAITING/PROCESSING이 남을 수 있으며 자동 복구는 아직 없다.
운영 설정: SBIZ_API_KEY, SBIZ_LOOKUP_DISTRICT_CODES(독립적으로 선정한 5자리 시군구 코드 쉼표 목록),
SBIZ_LOOKUP_TIMEOUT(기본8s, 최대30s). 지역 기본값은 빈 목록이다. 전국 검색이나 자동 지역 추정은 하지 않는다.
제한 시간은 외부 조회/비교 예산이다. DB 커밋·응답 전송 시간까지 포함한 HTTP 전체 SLA는 아니다.
모든 설정 지역의 모든 페이지를 확보해야 확정한다. 호출 상한100페이지/지역·총10만건과 제한 시간을 둔다.
대규모 범위는 매 제출마다 조회 비용이 커지므로 공공 후보 캐시/갱신과 요청량 제한은 후속 작업이다.
잘못된 ID/링크·시설 미입력은 400 INVALID_PLACE_SUBMISSION, 잘못된 JSON/enum은 400 INVALID_PARAMETER.
등록된 카카오 ID도 수정 제보로 201 접수한다.
같은 ID의 승인 대기 제안은 여러 건 접수할 수 있다.
기존 자체 장소에 카카오 ID가 없으면 동일 장소인지 판별할 수 없다. 이름만으로 추정 병합하지 않는다.
승인과 접수가 동시에 실행되는 경우 향후 승인 처리에서 재확인·병합해야 한다.
접수는 실제 카카오 장소의 존재나 사용자 시설값의 진실성을 인증하지 않는다.
카카오 ID 기반 수정 제보·관리자 목록/승인 API 구현. 최신 승인·사진 구현 기록 참조.

장소 제안 반려: `POST /api/admin/place-submissions/{id}/reject`, JSON `{"reason":"확인할 수 없는 시설 정보"}`.
세션 로그인과 CSRF 토큰 필요. 모든 관리자 역할 허용. reason은 공백만 불가·최대 500자이며 저장 시 양끝 공백을 제거한다.
200 ApiResponse.data는 `{"id":42,"status":"REJECTED"}`. 잘못된 입력 400 INVALID_PARAMETER,
없는 제안 404 PLACE_SUBMISSION_NOT_FOUND, 이미 승인/반려된 제안 409 PLACE_SUBMISSION_ALREADY_REVIEWED.
심사자는 세션 로그인 ID로 확인하며 요청 본문의 관리자 ID를 사용하지 않는다.
PESSIMISTIC_WRITE 조회와 상태 변경을 한 트랜잭션에서 처리한다. 향후 승인도 같은 잠금 조회를 사용해야 한다.
실제 DB 경합 검증은 아직이며, 서비스 단위 테스트는 DB 없이 권한·상태 전이·입력 경계를 검증한다.

승인 요청은 본문 없이 동일 카카오 ID로만 병합한다. existingCuratedPlaceId 수동 선택안은 폐기했다.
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

### 관리자 장소 제보 목록·상세 — 2026-09-15

목록·상세 조회 구현. `GET /api/admin/place-submissions`는 status=PENDING 기본, 전체 ALL, page=0, size=20(최대 100), createdAt/id 내림차순이다. 상세는 `GET /api/admin/place-submissions/{id}`. 응답 필드·지도 출처·익명 제보자·미구현 범위는 [조회 계약](admin-submission-query-2026-09-15.md)을 따른다. 승인과 사진·새 설명 확장은 후속이다.

- 제보 상세는 장소 정보·제보 사진·설명·시설·공공데이터 비교 상태와 결과를 표시한다. 관리자 세션 권한을 확인하며 공개 상세와 달리 검수용 대기/반려 제보도 조회할 수 있다.
- **지도용 응답:** 백엔드는 사용 가능한 공공데이터 비교 결과 또는 자체 장소 정보의 latitude/longitude를 함께 반환하고 좌표 출처를 구분할 수 있게 한다. 선택한 카카오 검색 좌표를 제보 DB에 복사해 두었다고 가정하지 않는다. 상세 조회 경로와 출처 필드명은 후속 확정한다.
- **프론트:** 지도 SDK로 위도·경도에 장소 핀을 표시하고 해당 위치를 중심으로 지도를 띄운다. 지도 이미지를 백엔드에서 생성하지 않는다.
- 비교 미일치/조회 실패 등으로 좌표를 확보하지 못한 제보는 좌표 없음 상태를 반환한다. 프론트는 위치 확인 필요를 안내하며 0,0이나 추정 좌표에 핀을 찍지 않는다. 좌표 없음은 제보 접수 실패를 뜻하지 않는다.
- **처리 동작:** PENDING에만 승인/반려 버튼을 활성화한다. 승인/반려 완료 건은 조회만 가능하며 결과와 반려 사유(반려된 경우)를 표시한다. 서버도 현재 상태를 검사하며 이미 처리된 제보의 재처리는 거절한다.
- 사진·설명·시설은 앞서 합의한 제보 단위 일괄 승인/반려를 따른다. 좌표 미확보 시 승인 가능 여부와 보완 절차는 별도 확정한다.
- 목록·상세 조회와 반려 API는 구현됐다. 사진 등 확장·승인 API는 아직 미구현이다.

### 관리자 장소 제보 목록 화면 계약 — 2026-09-15 (조회 구현)

- 최초 진입 시 대기 중을 기본 선택하고 GET /api/admin/place-submissions?status=PENDING을 요청한다.
- 목록은 접수 시각(createdAt) 내림차순으로 표시한다. 접수 시각이 같으면 id 내림차순으로 순서를 고정한다.
- 상태 필터는 전체·대기 중(PENDING)·승인(APPROVED)·반려(REJECTED)다. 상태 변경 시 서버에서 해당 목록을 다시 조회한다. 전체는 status=ALL, 페이지는 0부터 시작하며 size 기본 20·최대 100이다.
- 프론트는 기본 필터 선택·요청·목록 표시를 담당하고, 백엔드는 관리자 세션 권한 확인·상태 필터링·정렬을 담당한다. 공개 장소 목록의 기기 내 시설 필터와 구분한다.
- 목록·상세 조회는 구현됐으며 프론트 연동과 승인 구현은 별도다.

**인증 방식은 서버 세션 + 세션 쿠키다. JWT access/refresh token을 발급하지 않으며 Authorization: Bearer 방식으로 연동하지 않는다.** 프론트는 세션 쿠키를 유지하고 아래 CSRF 절차를 따른다. CSRF 토큰은 JWT나 로그인 인증 토큰이 아니다.

로그인은 관리자 전용이다. 일반 사용자의 모임 참여·장소 제보·개인 찜·익명 별점에 회원 로그인을 추가하지 않는다. 모임의 hostToken은 별도의 방장 권한 값이며 관리자 세션과 구분한다.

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

## 2026-09-12 익명 별점 합의 반영

[익명 별점 목표 설계](anonymous-rating-design-2026-09-12.md)를 따른다. place_rating은 공통 장소 ID·익명 식별값·점수로 구성하며 장소 ID+익명 식별값 복합 PK로 유일성을 보장한다. 같은 식별값의 재평가는 점수만 수정하고 평가 수를 늘리지 않는다. 평균·평가 수는 AVG/COUNT 조회로 계산한다. 회원·평가 이력·별도 집계 테이블은 추가하지 않는다. 점수는 INT·정수 1~5점이며 CHECK (score BETWEEN 1 AND 5)를 적용한다. API도 정수·범위를 검사한다. 평균은 소수 첫째 자리까지 반올림하고, 평가가 없으면 평균 null·평가 수 0, 화면에는 평가 없음을 표시한다. 익명 식별값은 Expo 프론트가 안전한 난수 UUID를 생성·기기에 보관해 재사용한다. DB 목표는 CHAR(36), 요청 전달 위치와 별점 API 세부 계약은 후속이다. 실제 DB/JPA는 V11 유지이며 목표 ERD만 변경했다. 과거 평가 구조 미설계 기록보다 이 합의를 우선한다.

2026-09-12 후속: [장소 API 계약](place-api-contract-2026-09-12.md)에 저장 시 공통 ID 발급·상세/도보 분리·응답 항목·Expo 익명 UUID 합의를 기록했다. 과거 미정 기록보다 우선하며 실제 구현은 후속이다.

## 2026-09-12 별점 저장·내 점수 조회 계약 확정

> **2026-09-22 구현 갱신:** 아래 두 HTTP API가 서비스·저장소와 연결됐다. 외부 전용 대상 저장은 stationName도 필요하며 역 주변 재검색으로 확인한다. score는 JSON 정수 1~5만 허용한다. 상세 오류·현재 요청 예시·미배포 범위는 [현재 별점 계약](rating-api-contract-2026-09-12.md) 상단을 우선한다. 아래 실제 API 미구현·정책 미정 표시는 당시 이력이다.

상세 기준: [별점 API 계약](rating-api-contract-2026-09-12.md).

| API | 요청 | 성공 응답 data |
|---|---|---|
| PUT /api/places/rating | 본문에 placeId 또는 kakaoPlaceId 중 하나와 score(정수 1~5) | placeId, myRating, averageRating, ratingCount |
| GET /api/places/rating/me | 쿼리에 placeId 또는 kakaoPlaceId 중 하나 | myRating (평가 없으면 null) |

두 API 모두 X-Anonymous-Id 헤더로 Expo 기기에 보관한 UUID를 전달한다. 저장·수정은 모두 200, 재평가는 점수만 수정한다. 공통 ID는 저장할 때만 필요 시 발급하고 조회는 생성하지 않는다. UUID가 없는 프론트는 내 점수 조회를 생략한다. 본문/쿼리 식별자 둘 다 전달·둘 다 누락, UUID 누락/형식 오류, 점수 범위/정수 위반은 400 INVALID_PARAMETER 목표다. 존재하지 않는/비공개 장소의 처리와 외부 장소 ID 유효성 확인은 후속이다. 실제 API·DB 구현 완료를 의미하지 않는다. 앞선 별점 경로·전달 위치 미정 기록보다 이 계약이 우선한다.

2026-09-12 사진 전송 확정: POST /api/place-submissions에 multipart/form-data로 submission(JSON)과 photos(JPEG 0~5개)를 한 요청으로 전송한다. 백엔드가 검증 후 비공개 저장하며 승인 사진만 제공한다. 접수 실패 시 이번 요청의 업로드 파일을 정리한다. 저장소 제공처·접근 URL·오류 세부는 후속이다. [상세 계약](submission-photo-design-2026-09-11.md#사진-전송-계약--2026-09-12). 실제 구현은 미적용.

## 2026-09-13 대리 입력 일괄 생성 완료 — 이전 미구현 기록보다 우선

- 경로 확정·구현: `POST /api/rooms/with-participants`, 성공 201.
- 요청: title(기존 1~100자 규칙), scheduledAt(선택 오프셋 일시), participants(3~8개, 각 nickname/station).
- expectedParticipantCount는 요청에 받지 않고 참가자 배열 길이로 계산한다.
- 응답: code, hostToken, title, expectedParticipantCount, participantCount, scheduledAt, status, createdAt, participants(id/nickname/station). hostToken은 생성 응답에만 포함하며 기존 조회에는 없다.
- 모임과 참가자 전원을 하나의 트랜잭션으로 저장한다. 입력 검증은 저장 전에 하고 DB 제약 오류는 전체 롤백 후 변환한다. uk_room_code 충돌만 새 트랜잭션으로 전체 생성 최대 3회 시도한다.
- 단건 추가의 독립 트랜잭션을 호출하지 않고, 검증만 공유한다. 닉네임 중복은 허용하고 저장 실패 시 전체를 롤백한다.
- 로그인/hostToken/CSRF 없이 공개 생성 가능. 대리 입력 생성 뒤 링크 단건 추가 가능하며 실제 최대 8명 제한을 그대로 적용한다.
- **재전송 제한:** 동일 요청을 다시 전송하면 새 모임이 생길 수 있다. 원자성이 요청 중복까지 방지하지는 않는다. 서버 멱등성은 미구현이며 저장 중 버튼 비활성화·자동 재시도 금지는 프론트 권장 동작이다. 응답 유실 후 안전한 재시도 계약은 후속 설계다.
- 모임/보안 자동 테스트 38개 통과. 실제 API 3·8명 생성 201, 생성 후 조회 인원 일치·조회 토큰 비노출 확인, 3명 모임의 링크 추가 201 확인.
- Case/case를 포함한 요청으로 DB UNIQUE 실패를 유도해 400 및 실패한 모임 0건·고아 참가자 0건 확인. 성공 검증 모임 2개·참가자 12개 정리 완료. 스키마 V13 유지, 새 권한 추가 없음.
- 다음 단위: 참가자 삭제의 구체 계약을 논의한 뒤 구현 → 모임 추천 → 확정·결과 조회.

## 2026-09-15 동명이인 허용·추천 응답 변경

- 같은 모임에서 닉네임·출발역이 같아도 각각 저장한다. 단건 추가와 일괄 생성 모두 허용한다. 참가자 식별자는 ID이며 닉네임은 표시용이다.
- V15로 닉네임 UNIQUE를 제거하고 `(room_id, id)` 일반 인덱스를 추가했다. 실제 최대 8명·추천 최소 3명 검증은 유지한다.
- GET `/api/rooms/{code}/midpoints`의 `participants`는 문자열 배열에서 `{participantId, nickname, station}` 객체 배열로 바뀐다.
- 후보별 `arrivals`와 `worst`의 기존 `participant` 대신 `participantId`, `nickname`, `station`을 제공한다. 시간·환승·점수 필드는 그대로다.
- `participantId`는 참가자 생성·모임 조회의 `id`와 같다. 프론트는 ID로 목록 키·삭제 대상·추천 결과를 연결해야 한다. 확인용 GET `/api/midpoints` 응답은 유지한다.
- 같은 요청을 다시 보내면 새 참가자를 생성한다. 재전송 중복 방지는 제공하지 않는다.
- 관련 자동 테스트 63개와 실제 DB/API 검증 완료. 프론트 연동은 별도다. [변경·검증 상세](participant-identity-2026-09-15.md).

```json
{"participantId":46,"nickname":"민수","station":"강남","seconds":1230,"duration":"20분 30초","transfers":0,"transferSeconds":0,"score":1230}
```

위 JSON은 `arrivals`의 항목 예시다. 같은 닉네임·역이어도 각 항목의 `participantId`는 다르다.

## 2026-09-15 추가 구현: 관리자 기본정보 보완 승인

이 절은 과거의 ‘편집 없는 승인’ 설명보다 우선한다.

POST `/api/admin/place-submissions/{id}/approve`에 선택 JSON 본문을 받는다.

```json
{"name":"확인한 카페명","roadAddress":"확인한 도로명 주소","latitude":37.5,"longitude":127.0,"sourceReference":"공식 매장 안내 직접 확인"}
```

- 본문 생략/null: 기존 자동 비교 기반 승인 유지. 본문을 보내면 다섯 항목 모두 필수이며 빈 객체도 거절한다.
- 문자열은 앞뒤 공백 제거 후 이름 100자, 주소 200자, 확인 근거 500자 이내. 위도 ±90, 경도 ±180 이내, 유효 소수 7자리 이하. 위반은 400 INVALID_PLACE_SUBMISSION.
- 관리자 확인값을 우선 사용하며 기존 DIRECT 출처 유형·확인 근거·확인 시각으로 저장한다. 제보 원본과 자동 비교 기록은 보존한다.
- 기존 ACTIVE 장소도 기본정보 보완 가능. 그 장소의 800m 역 연결만 재계산한다. 숨김 장소의 재공개는 계속 차단한다.
- 세션·CSRF 필수. 기본정보 반영·시설/설명/사진 승인·역 연결·승인 기록은 하나의 트랜잭션이다. 실패 시 함께 롤백한다.
- 시설·설명·사진 편집 및 임시 저장은 이번 범위에 없다. 입력은 관리자가 직접 확인한 정보다.
- 관리자 상세 currentPlace에 연결된 장소의 현재 name/roadAddress/latitude/longitude/sourceType/sourceReference를 제공한다. 승인 당시 스냅샷은 아니며 후속 승인으로 바뀔 수 있다. comparison은 자동 비교 기록 그대로이며 지도는 연결된 장소 좌표를 우선한다.
- DB 스키마 변경 없음. 관리자·장소 자동 테스트 통과(수동 보완, 입력 검증, 숨김 차단, 세션·CSRF, 본문 생략 호환, 상세 조회, 역 연결 재계산 포함).
- 이번 보완 기능의 실제 DB·실행 서버 적용 검증과 프론트 화면 연동은 아직 수행하지 않았다.


## 알림 계약 — 2026-09-21 현행

### 호출 경계

| 구분 | Path / 메서드 | Request | Response / 결과 |
|---|---|---|---|
| 내부 예약 작업 | HTTP 경로·메서드 없음 | 한국 시간 20시 일별 작업. 20:00~20:10에 5초마다 확인 | 작업 저장 후 RabbitMQ에 발행. 0건은 EMPTY, Slack 전송 없음 |
| 내부 RabbitMQ 메시지 | 기본 exchange, routing key `submission.notification`; HTTP 아님 | JSON `{"jobId":123}`. persistent 메시지, durable 큐 | 발행 confirm/return 확인; 소비 처리 정상 반환 후 AUTO ACK |
| 외부 Slack 전송 | `POST https://hooks.slack.com/services/{비공개 경로}` | `Content-Type: application/json`, `text` 문자열 | HTTP 200 및 공백 제거 본문 `ok`일 때만 성공. ApiResponse로 감싸지 않음 |

기존 `POST /api/place-submissions`는 제보 접수 API다. 제보 요청마다 큐에 발행하거나 Slack을 호출하지 않는다. 알림 활성화·재발행·Slack 전송용 공개 API는 없다. 채널 방문 알림이나 Slack 안에서 승인·반려하는 기능도 없다.

### Slack 요청 예시

```json
{"text":"[Meetudy 제보 알림]\n2026-09-21 20:00 기준 (한국 시간)\n검토가 필요한 미통지 제보가 3건 있습니다.\n관리자 화면에서 확인해 주세요."}
```

현재 메시지에는 건수와 기준 시각만 있으며 관리자 페이지 URL·버튼은 구현하지 않았다. 실제 Webhook URL은 `SLACK_WEBHOOK_URL` 비밀 설정으로만 관리한다. 프론트·노션·로그·저장소에 값을 기록하지 않는다. 연결 제한 3초, 연결부터 응답 본문까지 전체 10초, HTTP 내부 재시도·리다이렉트 없음. 비정상 HTTP·본문·타임아웃은 전송 실패로 반환하고 DB 재시도 정책이 처리한다.

### 집계·중복·재시도

- 대상: `submitter_type=ANONYMOUS`, `submission_status=PENDING`, `activated_at <= created_at < window_end`, 완료 기록 없음. 재시도 때도 현재 조건으로 다시 조회한다.
- `window_end`는 당일 한국 시간 20시다. `window_start`는 최초 활성화 또는 마지막 SUCCEEDED/EMPTY 경계이며, 실제 제보 조회 하한은 항상 최초 활성화 시각이다. 늦게 커밋된 미통지 제보를 다음 날 포함하기 위해 둘을 구분한다.
- 활성화 행 `id=1`을 명시적으로 한 번 저장하고 재시작·재활성화 시 기존 시각을 보존한다. 당일 20시 이후(정각 포함)에 활성화하면 첫 집계 종료는 다음 날 20시다.
- 작업 저장 커밋 → 발행 예약 커밋 → 큐 발행. `publish_not_before`가 최소 120초 발행 간격을 보장한다. DB와 RabbitMQ를 하나의 원자적 트랜잭션으로 묶지 않으며 미발행·불확실한 발행은 DB에서 복구한다.
- 소비자는 조건부 UPDATE로 실행권을 획득한다. 실행권 60초와 매 실행 UUID 토큰을 사용하고 외부 호출 중 DB 잠금을 유지하지 않는다. 성공 시 작업 완료와 이번 전송에 선택한 제보 ID들의 receipt INSERT를 같은 트랜잭션으로 커밋한다.
- 전송 실패는 기본 120초 후 재시도하며, 다음 시도가 `window_end + 10분`을 넘으면 FAILED로 보존한다. 스케줄러 주기 때문에 정확히 120초에 시작한다고 보장하지 않는다. 기한은 전송 시작을 제한하며 마지막 요청 응답은 이후에 끝날 수 있다.
- 다음 날은 이전 실패 작업을 재사용하지 않고 아직 PENDING인 미통지 제보를 새 작업에 포함한다. 기한이 지난 모든 행을 강제로 FAILED로 정리하는 작업은 없다.
- 이미 완료된 작업·다른 소비자가 실행 중인 작업은 중복 처리하지 않는다. 다만 Slack 성공 뒤 응답 유실/DB 저장 실패는 재전송될 수 있다. DB 토큰은 늦은 DB 갱신을 막지만 이미 나간 HTTP 게시를 취소하지 못한다. 정확히 한 번 게시를 보장하지 않으며 누락보다 드문 중복을 선택했다.
- 잘못된 메시지·없는 작업·DB 처리 예외는 재큐잉 없이 거절하여 `submission.notification.dlq`에 격리한다. DLQ는 자동 소비·복귀·TTL이 없다. 유효한 DB 미완료 작업의 복구는 스케줄러가 담당한다. Slack 전송 실패를 DB에 정상 기록한 경우는 ACK한다. 종료 중 미완료 전달은 재전달할 수 있다.
- 소비자 1개, prefetch 1, durable 정상 큐/격리 큐. 현재 classic 큐의 dead-letter 전달 자체는 무손실 감사 저장소를 보장하지 않는다.

### 정상 처리 시퀀스

```mermaid
sequenceDiagram
    participant S as Spring 스케줄러
    participant D as MySQL
    participant Q as RabbitMQ
    participant C as 같은 앱의 소비자
    participant W as Slack Webhook
    S->>D: 일별 작업 저장 및 커밋
    S->>D: 발행 예약(120초) 및 커밋
    S->>Q: jobId 발행 / confirm 확인
    Q->>C: 작업 전달
    C->>D: 조건부 실행권 획득(60초·토큰)
    C->>D: 활성화 이후 미통지 PENDING ID 조회
    alt 대상 없음
        C->>D: EMPTY 커밋
    else 대상 있음
        C->>D: 토큰·기한 검사 / 시도 횟수 기록
        C->>W: POST text (전체 10초 제한)
        W-->>C: 200 + ok
        C->>D: SUCCEEDED + 선택 ID 완료 기록 원자적 커밋
    end
    C-->>Q: 정상 반환 후 AUTO ACK
```

### 선택 이유

MySQL+스케줄러만으로도 현재의 하루 한 번 알림은 구현할 수 있었다. 팀은 비동기 처리·큐 사용 경험을 목표에 포함하여 RabbitMQ를 선택했다. MySQL은 업무 상태와 재발행 근거, RabbitMQ는 작업 전달을 맡는다. 큐가 DB 완료 기록을 대체하지 않는다.

시간 범위만 저장하는 안은 늦게 커밋된 제보를 놓칠 수 있어 제보별 완료 기록으로 변경했다. 접수와 집계를 잠금으로 직렬화하는 대안보다 접수 지연을 줄이는 쪽을 선택했다. 오류 메시지는 폐기 또는 무한 재큐잉 대신 별도 DLQ에 보관한다. Slack은 이미 사용하는 팀 채널에 검토 안내를 모으기 위해 선택했다.
# 2026-09-22 장소 상세 조회 추가

`GET /api/places/detail`: `placeId` 또는 `kakaoPlaceId` 중 정확히 하나를 전달한다. 외부 전용 장소는 `stationName`도 필요하다. 로그인·익명 UUID 없이 `ApiResponse<PlaceDetailResponse>`로 승인 기본정보·사진 `{id,url}`·설명·시설·평균 별점과 평가 수를 반환한다. 공통 ID 없는 외부 장소는 `placeId=null`이며 조회로 ID를 생성하지 않는다. 잘못된 선택자는 400, 없는/비공개/재검색 미발견 장소는 404, 외부 제공처 실패는 502다. 도보 경로는 포함하지 않는다. 상세 계약은 `docs/place-api-contract-2026-09-12.md` 참조.

</details>
