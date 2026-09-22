# 장소 API 후속 합의 — 2026-09-12

> **2026-09-22 상세 HTTP 연결 완료:** PlaceDetailController와 공개 GET 보안 설정을 연결했다. `GET /api/places/detail?placeId=123` 또는 `?kakaoPlaceId=456&stationName=강남`으로 조회한다. 외부 전용 공통 ID도 stationName이 필요하다. 로그인·익명 UUID는 필요 없다. 상세 HTTP 13개·상세 서비스 15개·기존 별점 HTTP 33개 테스트 통과. HTTP 검증은 MockMvc이며 DB·카카오 대역을 사용했다. 실제 서버 배포·실시간 외부 호출 검증은 미수행이다. 아래 컨트롤러 미구현 기록은 당시 상태이며, 도보 API는 후속이다.

> **2026-09-22 외부 장소 재검색 합의:** 역 주변 목록에서 선택한 외부 장소는 stationName과 kakaoPlaceId를 함께 받아 같은 역 800m 범위를 재검색하고 ID가 일치하는 결과의 정보·좌표를 사용한다. 아래 외부 ID 단독으로 기본정보를 확보하는 목표는 이 합의에 맞춰 보완한다. 공통 조회 서비스만 구현했고 HTTP API는 아직 없다. 외부 전용 placeId도 공통 ID 연결만으로 좌표를 확보할 수 없으므로 검색 맥락이 필요하다. [범위·오류·남은 설계](external-place-resolution-2026-09-22.md).

역할: 공통 식별·상세·도보·Expo 익명 평가 계약. 목표 명세이며 서비스 코드·DB/JPA V11은 변경하지 않았다. 과거 제공처 미정/출구별 비교 추천안보다 아래 후속 합의를 우선한다.

## 공통 식별

- 목록·상세 조회만으로 새 공통 ID를 생성하지 않는다. 별점·제보 저장 시 기존 연결을 조회하고 없으면 생성한다.
- `placeId`는 `place_identity.id`다. 기존 curated_place의 행 ID와 혼동하지 않는다. 저장 응답에는 공통 `placeId`를 반환한다.
- 자체 장소는 공통 ID와 연결된 kakaoPlaceId(있는 경우)를 전달한다. 외부 후보는 kakaoPlaceId를 전달하고 공통 ID가 아직 없으면 placeId=null이다.
- 동일 카카오 ID의 중복 발급은 DB UNIQUE로 방지하고 충돌 시 기존 연결을 재사용한다. 카카오 이름·주소를 공통 식별 테이블에 복사하지 않는다.

## 상세 조회

### 2026-09-22 응답 구조 합의·DTO 추가

사용자 합의에 따라 PlaceDetailResponse를 추가했다. photos는 `{id, url}` 배열이며 url은 기존 공개 사진 API의 상대 경로(`/api/place-photos/{id}`)다. 프론트는 API 서버 주소를 기준으로 해석한다. 사진 원본 바이트는 상세 JSON에 넣지 않는다. 승인순 정렬·첫 사진 대표 원칙을 유지하고 사진이 없으면 빈 배열을 반환하며 기본 이미지는 프론트에서 표시한다.

facilities는 powerLevel, seatLevel, wifiStatus, reservationStatus, sizeLevel을 묶은 객체다. 목록의 기존 enum을 재사용하고 미확인은 UNKNOWN이다. 외부 장소에 승인 정보가 없다면 사진은 빈 배열·설명은 null·시설은 UNKNOWN으로 제공한다. 자체 장소에 좌표가 없으면 latitude/longitude는 null이다.

PlaceDetailResponse와 PlaceDetailService를 구현했다. 상세 컨트롤러와 도보 API는 아직 미구현이다. 아래 필드 표와 공통 ID 비생성 정책은 유지한다.

### 2026-09-22 상세 서비스 연결·검증

- 공개 자체 장소는 DB의 승인 기본정보·시설·설명, 기존 공개 사진 ID 조회, 별점 집계를 조합한다. 카카오 ID로 요청해도 자체 장소가 있으면 승인 정보를 우선한다. 좌표 없는 자체 장소는 null 좌표로 상세 기본정보를 제공한다.
- 외부 전용 대상은 역 이름으로 재검색한다. 읽기 트랜잭션을 종료한 뒤 외부 호출하고, 새 읽기 트랜잭션에서 승인/숨김 및 공통 ID 연결을 다시 확인한다. 조회 중 공통 ID를 발급하지 않는다.
- 재검색 중 승인됐다면 자체 정보를 우선하고, 숨겨졌다면 PLACE_NOT_AVAILABLE로 차단한다. ID 연결이 다른 외부 ID로 바뀌면 잘못된 좌표와 섞지 않고 조회를 거절한다.
- 공통 ID 없는 외부 장소는 placeId=null, 평균=null/개수=0이다. 외부 전용 공통 ID에 기존 별점이 있으면 그 집계를 사용한다. 승인 정보가 없으면 사진 빈 배열·설명 null·시설 UNKNOWN이다.
- 상세 서비스 15개 + 외부 조회 29개 = 44개 테스트 통과. DB/카카오는 대역이며 실제 DB·실시간 카카오·HTTP 상세 응답 검증은 아직 아니다. 기존 스키마 변경·배포는 수행하지 않았다.

`GET /api/places/detail?placeId=123` 또는 `GET /api/places/detail?kakaoPlaceId=456`.

두 식별자 중 정확히 하나가 필수이며 둘 다 있거나 없으면 400이다. 조회 과정에서 공통 ID를 생성하지 않는다. 기존 연결이 있으면 placeId를 반환하고 없으면 null이다.

응답 data의 합의 항목:

| 구분 | 필드 |
|---|---|
| 식별 | placeId, kakaoPlaceId |
| 기본 | name, address, latitude, longitude, placeType |
| 승인 정보 | photos, description, facilities |
| 별점 | averageRating, ratingCount |

photos가 없으면 빈 배열과 기본 이미지, description이 없으면 null, 시설 미확인은 시설별 기존 UNKNOWN 기준이다. 평균은 소수 첫째 자리 반올림, 평가가 없으면 null/0 및 화면의 평가 없음 표시다. 승인된 사진·설명·시설만 공개한다. 기기 찜 여부·모임 방장 여부는 상세 응답에서 제외한다. 프론트가 각 맥락에서 판단하되 확정 요청의 방장 권한은 서버에서 검증한다.

## 도보 조회

> **2026-09-23 실호출 추가 검증:** 실제 카카오 검색→재검색→도보→MockMvc 컨트롤러 응답 성공(108초·117m·2단계). DB와 역 중심점은 테스트 대역/고정값이다. 실행 서버·실제 DB 종단 검증 및 배포는 여전히 미수행. [검증 범위](walking-api-2026-09-23.md) 참조.

> **2026-09-23 HTTP 연결 완료:** 공개 GET `/api/places/walking-route`와 컨트롤러를 연결했다. 관련 테스트 52개 통과. 프론트 연결용 [요청·응답·오류 명세](walking-api-2026-09-23.md)를 따른다. 아래 컨트롤러 미구현 기록은 당시 상태다. 실제 카카오 종단 호출·배포는 미수행이며 프론트 구현은 프론트 담당이다.

### 2026-09-23 도보 서비스 연결

- `PlaceWalkingService`가 역 중심점과 `PlaceDetailService`에서 확보한 공개 장소 좌표를 `KakaoWalkingClient`에 전달한다. 역 이름은 필수이며 앞뒤 공백을 제거한다. 장소 선택자·공개 상태·외부 재검색 정책은 상세 서비스를 재사용한다.
- 응답은 stationName/placeId/kakaoPlaceId/durationSeconds/distanceMeters/steps다. 각 단계는 durationSeconds/distanceMeters/guidance/points이며 좌표 순서는 [경도, 위도]다. 분 표시 전 원래 초를 유지한다.
- 좌표 없는/범위를 벗어난 장소는 WALKING_ROUTE_UNAVAILABLE로 처리하고 도보 호출하지 않는다. 비공개/없는 장소와 외부 재검색 오류는 기존 상세 오류를 유지한다. 호출 시작 시 공개 상태를 검사하며 도보 응답 대기 중 상태 변경까지 잠금으로 막지는 않는다.
- NOT_SUPPORTED로 호출자의 트랜잭션을 중단하고 외부 요청한다. 조회 중 ID 발급·자동 재시도·시간 추정은 없다. 현재 상세 재사용으로 사진/별점 조회도 수행하며, 호출량 개선 시 좌표 조회 공통화는 후속이다.
- 도보 서비스 14개 + 클라이언트 13개 + 상세 서비스 15개 = 42개 통과. 의존성 대역 및 프록시 전파 설정을 검증했으며 실제 DB 트랜잭션 중단·실시간 카카오·HTTP 도보 API·배포 검증은 아직이다. 다음은 도보 컨트롤러 연결이다.

### 2026-09-23 카카오 도보 클라이언트 구현

- `KakaoWalkingClient`가 `/v2/routing/walk`에 WGS84 좌표와 SHORTEST를 명시해 요청한다. 소요초·거리(m)·단계 안내·[경도, 위도] 좌표를 읽는다. 시간의 분 단위 화면 표시는 아직 연결하지 않았다.
- 10초 제한, 자동 재시도·직선거리 대체·응답 저장 없음. 비정상 HTTP, OK가 아닌 탐색 상태(SAME_POINT 포함), 빈 응답, 누락/음수 시간·거리, 잘못된 경로 좌표는 `WALKING_ROUTE_UNAVAILABLE`(502)로 처리한다.
- 클라이언트 테스트 13개 통과. 통신 대역과 실제 JSON 디코더를 사용했으며 실시간 카카오 호출은 하지 않았다. 역·장소 좌표를 조합하는 서비스와 도보 컨트롤러는 아직 미구현이다.
- 다음 단위: 서버에서 확보한 역·장소 좌표를 클라이언트에 전달하는 서비스. 목록 전체 도보 호출 정책은 별도 후속이다.
- 제공처 응답 계약 확인: https://developers.kakao.com/docs/ko/kakaomap/rest-api (2026-09-22 확인).

`GET /api/places/walking-route`: stationName 필수, placeId 또는 kakaoPlaceId 중 정확히 하나 필수.

상세 조회와 분리하고 서버가 확보한 역·장소 좌표로 카카오 SHORTEST를 호출한다. 도보 소요초·거리(m), [경도, 위도] 순 경로 좌표, 단계별 안내를 반환한다. 출구 안내는 반환된 경우 활용하며 출구 번호 별도 필수 필드는 두지 않는다. 기준점은 역 검색 중심 좌표이며 실제 승강장과 같지 않고 역사 내부 구간이 포함될 수 있다.

실패 시 직선거리 기반 시간을 대체 제공하지 않는다. 프론트는 도보 정보를 불러오지 못했다는 안내와 재시도를 표시하며 상세·확정은 계속 이용할 수 있다.

## 익명 평가

Expo 프론트가 첫 평가 시 안전한 난수 UUID를 생성·기기 보관하며 이후 요청에도 같은 값을 전달한다. 회원·관리자 세션은 사용하지 않는다. 상세는 [별점 설계](anonymous-rating-design-2026-09-12.md)를 따른다.

## 구현 전 남은 계약

- 별점 저장·조회 경로와 UUID 헤더·요청/응답은 [별점 API 계약](rating-api-contract-2026-09-12.md)으로 확정했다. 장소 유효성/공개 상태 정책 및 일부 오류 계약은 후속이다.
- photos/facilities/도보 안내의 내부 필드와 오류 코드·상태, 목록 도보시간 호출 방식.
- 외부 장소 ID만으로 상세 정보·좌표를 다시 확보하는 방법. 카카오의 ID 단건 조회 API가 있다고 가정하지 않으며, 기존 검색 흐름과 연결 가능성을 확인해야 한다.
- 통합 제보의 submission 내부 필드·응답 세부와 저장소 제공처·사진 접근 URL 방식. 전송은 POST /api/place-submissions multipart(submission JSON + photos 0~5개), 백엔드 경유 비공개 저장·승인 후 공개로 확정했다.
- 기기 찜의 외부 ID와 공통 ID 연결·중복 방지 규칙.
