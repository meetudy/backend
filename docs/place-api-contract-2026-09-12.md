# 장소 API 후속 합의 — 2026-09-12

역할: 공통 식별·상세·도보·Expo 익명 평가 계약. 목표 명세이며 서비스 코드·DB/JPA V11은 변경하지 않았다. 과거 제공처 미정/출구별 비교 추천안보다 아래 후속 합의를 우선한다.

## 공통 식별

- 목록·상세 조회만으로 새 공통 ID를 생성하지 않는다. 별점·제보 저장 시 기존 연결을 조회하고 없으면 생성한다.
- `placeId`는 `place_identity.id`다. 기존 curated_place의 행 ID와 혼동하지 않는다. 저장 응답에는 공통 `placeId`를 반환한다.
- 자체 장소는 공통 ID와 연결된 kakaoPlaceId(있는 경우)를 전달한다. 외부 후보는 kakaoPlaceId를 전달하고 공통 ID가 아직 없으면 placeId=null이다.
- 동일 카카오 ID의 중복 발급은 DB UNIQUE로 방지하고 충돌 시 기존 연결을 재사용한다. 카카오 이름·주소를 공통 식별 테이블에 복사하지 않는다.

## 상세 조회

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
