# 관리자 승인·DB 사진·설명 — 2026-09-15

역할: 구현된 계약과 검증 결과를 기록한다. 이전 저장소 키 설계보다 이 문서를 우선한다.

## 접수와 공개

- POST `/api/place-submissions`: 기존 JSON 요청 유지. 사진은 multipart/form-data의 `submission`(application/json)과 반복 `photos` 파트로 전송한다. 등록된 카카오 ID도 수정 제보를 받는다.
- `description`: 선택, 앞뒤 공백 제거 후 최대 2000 Unicode 코드포인트. 생략/null/공백은 승인 시 기존 설명 유지. 근거용 `note`와 분리한다. 시설은 여전히 최소 하나 필수다.
- 사진: JPEG 0~5장, 긴 변 2048px 이하, 장당 5,000,000바이트, 합계 25,000,000바이트. 프론트가 축소·변환하고 서버가 실제 형식/해상도/디코딩/용량을 재검증한다. 전체 multipart 요청 상한은 26,000,000바이트다.
- V14의 `place_submission_photo.image_data MEDIUMBLOB`에 저장한다. 외부 저장소는 사용하지 않는다. 사진과 제보는 같은 트랜잭션으로 저장하므로 사진 저장 실패 시 접수도 롤백한다.
- 잘못된 사진·설명은 400 INVALID_PLACE_SUBMISSION. 전송 계층의 multipart 크기 초과는 파일 처리 전 거절된다.

## 승인과 반려

- POST `/api/admin/place-submissions/{id}/approve`: 본문 생략 또는 아래 보완 항목 다섯 개를 갖춘 선택 JSON. 관리자 세션·CSRF 필요, 모든 관리자 역할 허용. 200 `ApiResponse.data={"id":45,"status":"APPROVED"}`.
- 시설·설명·사진은 제보 전체를 승인/반려한다. 기본정보는 선택 본문으로 직접 확인값을 보완할 수 있다. 기존 반려 요청은 `{"reason":"사유"}`를 유지한다.
- PENDING만 처리한다. 없는 제보 404, 이미 처리한 제보 409. 같은 제보의 승인/반려는 행 잠금으로 직렬화한다.
- 동일 카카오 ID는 공통 식별자의 UNIQUE와 잠금으로 같은 장소에 병합한다. 기존 ACTIVE 장소의 제출 시설만 갱신하고, 새 설명이 있을 때만 교체한다. 반려는 기존 공개값을 바꾸지 않는다.
- 신규 장소는 자동 비교의 MATCHED 기본정보 또는 관리자 보완 본문의 유효한 이름·주소·좌표·확인 근거가 필요하다. 확보되지 않았거나 기존 장소가 비공개면 400이다. 현 모델은 CAFE만 지원하며 임의 장소 ID 변경은 제공하지 않는다.
- 신규 장소 생성·시설/설명 반영·800m 역 연결·승인 상태 기록은 하나의 트랜잭션이다.

## 조회 API

| 메서드·경로 | 응답 |
|---|---|
| GET `/api/admin/place-submissions/{id}` | 기존 상세에 제출 `description` 추가 |
| GET `/api/admin/place-submissions/{id}/photos` | ApiResponse.data: 표시순 사진 ID 배열, 없는 제보 404 |
| GET `/api/admin/submission-photos/{id}` | 인증된 관리자에게 JPEG 원본 바이트 |
| GET `/api/places/{placeId}/content` | 공통 식별자 기준 ApiResponse.data: description, photoIds |
| GET `/api/place-photos/{id}` | APPROVED 제보이면서 ACTIVE 장소일 때만 JPEG 바이트, 그 외 404 |

사진 응답은 JSON 감싸기를 사용하지 않고 image/jpeg와 Cache-Control:no-store로 전달한다. 사진 ID 목록 조회는 BLOB을 읽지 않는다. 승인 시각·제보 ID·제보 내 표시순으로 누적하며 첫 사진이 대표다. content는 현재 자체 ACTIVE 장소에 제공하며 없는 장소는 404다.

## 검증

- 관련 모임·관리자·제보·사진 자동 테스트 66개 통과. 기존 시설 부분 갱신/설명 유지·교체, 중복 승인, 승인 불가 기본정보, 사진 형식·크기·개수·손상, 사진 저장 실패 시 롤백 포함.
- 실제 V14 Flyway 적용 및 JPA validate 성공. 적용 전 백업은 git 제외 경로에 보관한다.
- 실제 multipart 접수 201, 대기 사진 공개 404, 관리자 사진 200 JPEG, 승인 200, 승인 사진 공개 200, 재승인 409 확인. 신규 승인 검증에는 합성 장소의 비교 결과만 MATCHED로 준비했다. 외부 제공처 자동 매칭 정확도를 검증한 것은 아니다.
- 실제 content 응답에서 한글 설명과 사진 ID 확인. 검증 데이터 정리 후 기존 장소/공통 ID/제보 각각 39건, 역 연결 86건 유지.
- 기존 장소 수정·설명 유지 및 반려 비공개 정책의 전체 HTTP 시나리오, 같은 장소에 대한 동시 승인 실DB 경합은 후속 검증이다.

## 남은 통합 범위

카카오 ID 없는 자체 장소의 공통 placeId 접수, 기존 facility_report 이전·제거, 프론트 연동은 아직 남아 있다. 대화 가능·장소 유형 확대는 9/23 합의에 따라 요청 시 재검토한다. 현 구현은 수정 제보도 기존 외부 비교 흐름을 실행한다. 설명 삭제 기능은 없다.

신규 환경에서는 V14 이후 `scripts/update-runtime-photo-grants.ps1`로 런타임 권한을 부여한다. 기존 카카오 컬럼은 삭제하지 않는다.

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
