# 관리자 제보 목록·상세 조회 — 2026-09-15

## 구현 범위

- 관리자 목록·상세·사진·승인·반려 API가 구현됐다. 이 문서는 조회 계약을 다루며 승인 시 선택 기본정보 보완은 [승인·사진 계약](admin-approval-photo-2026-09-15.md)을 따른다.
- GET /api/admin/place-submissions: status=PENDING 기본, ALL/APPROVED/REJECTED 지원. page=0 기본, size=20 기본(1~100). createdAt DESC, id DESC 고정 정렬.
- 응답 data: items, page, size, totalElements, totalPages, hasNext. 각 item: id/name/roadAddress/kakaoPlaceId/kakaoPlaceUrl/status/submitterType/createdAt.
- GET /api/admin/place-submissions/{id}: submission(목록 요약), facilities, note, sourceType, evidenceReference, observedAt, comparison, map, reviewedAt, rejectionReason, reviewable, description, currentPlace.
- 모든 관리자 등급에서 세션 인증 후 조회 가능. 비로그인은 401, 비활성 계정은 403. 서비스도 활성 계정을 재검사한다. 잘못된 목록 옵션은 400, 없는 제보는 404 PLACE_SUBMISSION_NOT_FOUND.

## 표시 규칙과 한계

- 원본 장소명·주소가 비어 있고 MATCHED 비교 결과가 있으면 비교 결과의 이름·주소로 보완한다. 비교 자료는 운영자의 확인 대상이며 승인된 공개 정보가 아니다. 없는 값은 프론트에서 '정보 확인 필요'로 표시한다.
- 비교 결과 전체는 comparison에 포함한다. map은 연결된 자체 장소의 유효한 현재 좌표(CURATED)를 우선하며 없으면 MATCHED 공공데이터 좌표(PUBLIC_DATA)를 사용한다. 둘 다 없으면 좌표를 만들지 않는다. currentPlace는 연결된 자체 장소의 현재 기본정보이며 승인 당시 스냅샷이 아니다. 카카오 API를 조회 시 호출하거나 좌표를 추정하지 않는다.
- submitterType=ANONYMOUS는 '익명 제보자'로 표시한다. 사용자 ID·프로필은 제공하지 않는다. SYSTEM/GDG/ADMIN 등 기존 출처는 실제 유형을 표시한다.
- facilities는 제보된 시설값이다. note는 기존 검수 메모이며 새 공개 상세설명 필드로 취급하지 않는다. 사진·description·카카오 ID 기반 수정 제보는 구현됐다. [승인·사진 계약](admin-approval-photo-2026-09-15.md)을 따른다. 공통 ID 직접 제보는 후속이며 사진이 없을 때 프론트 기본 이미지를 사용한다.
- reviewable은 PENDING 상태 여부다. PENDING만 승인/반려할 수 있으며 이미 처리된 제보의 재처리는 거절한다. 버튼 표시 외에도 서버가 권한과 상태를 검사한다.
- 시각은 서울 UTC 오프셋(+09:00)을 포함한다. 없는 선택값은 null 또는 직렬화 설정에 따라 생략될 수 있다.
- 조회는 읽기 전용 트랜잭션이다. 목록의 비교 기록을 ID 목록으로 일괄 조회하며 제보 상태·공개 정보는 변경하지 않는다. DB 스키마·권한 추가 없음.

## 2026-09-15 조회 구현 당시 검증

모임·관리자 자동 테스트 52개 통과(실패·오류 0). 기본 PENDING 바인딩, 세션 401/비활성 403, 상태 필터·정렬 요청·페이지 정보, 일괄 비교 조회, 좌표 출처, 없는 제보 404, 처리 상태 표시를 검증했다.
실제 개발 SUPER_ADMIN 세션으로 전체/승인 39건 중 size=2 페이지 및 상세 조회 200, 대기/반려 0건 빈 목록, 비로그인 401·잘못된 필터 400·없는 상세 404 확인. 대기·반려 실제 데이터는 없어 해당 내용은 자동 테스트 범위다. 조회로 제보 데이터를 변경하지 않았고 검증 세션은 로그아웃했다. 최신 서버 실행·JPA validate 완료.
