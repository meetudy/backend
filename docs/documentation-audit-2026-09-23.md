# 문서·ERD 점검 — 2026-09-23

## 범위와 기준

작업 시작 당시 Markdown **51개**(README 포함, 로컬 Git 제외 문서·실험 기록 포함)를 목록화하고 상태 표현·API·스키마·설정·검증 기록을 대조했다. 기존49개를 갱신하고 캐시/요청 제한 문서2개는 현행과 맞아 유지했다. 현재 상태와 이 점검표2개를 추가하여 **총53개**다. 빌드 산출물·Git 내부·의존성 디렉터리는 대상에서 제외했다.

- 실행 기준: Controller/보안 필터의 실제 경로, DTO와 값을 조립하는 Service, 엔티티, V1~V21, application.yml·build.gradle·배포 파일.
- AWS 기준: 사용자가 제공한 터미널·HTTP·수신 기록만 반영. 이번에 서버·DB에 접속하거나 배포하지 않았다. 프론트 코드는 이 저장소의 점검 대상이 아니다.
- 과거 측정·검증 수치는 변경하지 않았다. 날짜별 기록은 당시 이력으로 표시하고 현재 명세는 별도 본문으로 분리했다. 외부 약관·라이선스 원출처의 새 법률 검토나 외부 링크 생존 확인은 수행하지 않았다.
- AGENTS/CLAUDE의 학습 지침은 유지했다. 닉네임 유일성·stateless 예외·통합 테스트·작업 시작점처럼 현재 코드와 충돌하는 지침은 갱신했다. question.md는 학습 이력을 보존하고 상태 안내만 추가했다.

## 바로잡은 불일치

| 이전 표현 | 현재 기준 |
|---|---|
| V11/V20이 전체 최신 스키마, 별점 미배포 | 소스 V21, AWS V21·별점 저장/수정/조회 확인 |
| 상세·도보·관리자 조회·승인·사진 미구현 | 해당 API 구현. 선택 기본정보 보완과 DB JPEG 저장 포함 |
| 닉네임 유일, 확정/재확정이 다음 구현 | V15 동명이인 허용, ID 식별. 서버 확정 API 제외 |
| 모든 카카오 결과는 요청 직후 폐기 | 역 주변 성공 검색만 완료 후1분 메모리 캐시. AWS 캐시 배포 미확인 |
| 알림은 아직 OFF/미전송 | 코드 기본OFF, AWS ON 확인. 첫 정기 작업 완료 검증은 남음 |
| ERROR 알림은 로컬만 검증 | AWS 활성화·별도 시험 JVM 수신 확인. 실제 API JVM의 HTTP 장애 경로는 미검증 |
| 사진 외부 저장소·업로드 실패 파일 정리 예정 | V14 MEDIUMBLOB, 접수/사진 원자적 저장. 비교 실패는 접수 취소 아님 |
| 유형·대화 가능 확장을 바로 구현 | 현재 CAFE·기존 시설 다섯 조건. 확대는 요청 시 재검토 |
| 관리자 지도는 공공 좌표 우선 | 연결된 자체 장소의 현재 좌표 우선, 없으면 MATCHED 공공 좌표 |

## 문서로 해결되지 않는 발견

목록 CURATED.sourceId는 curated_place.id이고 상세·별점 placeId는 place_identity.id다. 초기 이전 때 숫자가 같아도 같은 식별자가 아니다. 문서 점검 당시 목록 DTO에 공통 ID가 없는 문제를 발견했고, 후속 사용자 승인으로 placeId 추가를 구현·테스트했다. 카카오 ID 없는 자체 후보도 연결된 공통 ID를 반환한다. AWS 배포·프론트 반영은 후속이다. 카카오 연결 후보는 kakaoPlaceId로 상세를 조회할 수 있다. [현황과 후속 범위](current-system-status.md).

최초 Markdown 점검에서는 DBML·Chen의 목표/물리 차이를 표시했다. 이후 사용자 요청으로 [DBML](erd.dbml)과 [Chen](erd-chen.drawio)도 V1~V21 기준으로 정비했다. 미구현 유형·대화 가능·제보 공통 ID 직접 FK를 제거하고 실제 남은 레거시 테이블·호환 컬럼을 복원했다. 목록 placeId는 응답 보완이며 DB 변경이 아님을 ERD·도메인에 반영했다. 일부 코드 주석·Swagger 설명의 과거 비저장/확정 표현은 코드 후속 정리 대상이다.

DBML은18개 테이블·164개 컬럼·15개 FK·52개 CHECK·23개 명시 보조 인덱스를 담는다. Chen은 관계별8쪽으로 나누고 주요 키·선택 관계·복합 PK를 표시했다. 전체 물리 속성은 DBML, 이전 목표의 경위는 Markdown 하단 접힌 이력으로 구분한다.

## 파일별 처리

아래 링크는 로컬 Git 제외 문서도 포함한다. Git 제외 정책은 바꾸지 않았으므로 커밋만으로 모든 로컬 학습·실험 문서가 공유되지는 않는다.

| 문서 | 처리 |
|---|---|
| [AGENTS.md](../AGENTS.md) | 현재 지침 충돌 수정; 학습/실험 이력 보존 |
| [CLAUDE.md](../CLAUDE.md) | 현재 지침 충돌 수정; 학습/실험 이력 보존 |
| [docs/admin-approval-photo-2026-09-15.md](admin-approval-photo-2026-09-15.md) | 현행 필드·구현/서버 상태 수정 |
| [docs/admin-security-review-2026-09-10.md](admin-security-review-2026-09-10.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/admin-submission-query-2026-09-15.md](admin-submission-query-2026-09-15.md) | 현행 필드·구현/서버 상태 수정 |
| [docs/anonymous-rating-design-2026-09-12.md](anonymous-rating-design-2026-09-12.md) | 현행 필드·구현/서버 상태 수정 |
| [docs/api.md](api.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/current-system-status.md](current-system-status.md) | 신규 통합 현황 |
| [docs/deployment-rehearsal-2026-09-17.md](deployment-rehearsal-2026-09-17.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/design-discussions.md](design-discussions.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/development-status-2026-09-10.md](development-status-2026-09-10.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/development-status-2026-09-11.md](development-status-2026-09-11.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/domain.md](domain.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/erd.md](erd.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/error-log-slack-2026-09-23.md](error-log-slack-2026-09-23.md) | 현행 필드·구현/서버 상태 수정 |
| [docs/external-place-resolution-2026-09-22.md](external-place-resolution-2026-09-22.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/kakao-nearby-cache-2026-09-23.md](kakao-nearby-cache-2026-09-23.md) | 대조 완료; 기존 현행 내용 유지 |
| [docs/kakao-public-data-policy-review-2026-09-10.md](kakao-public-data-policy-review-2026-09-10.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/kakao-walk-verification-2026-09-12.md](kakao-walk-verification-2026-09-12.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/location-input-decision.md](location-input-decision.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/m5-place-data-flow.md](m5-place-data-flow.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/manual-deployment-2026-09-17.md](manual-deployment-2026-09-17.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/notification-aws-readiness-2026-09-21.md](notification-aws-readiness-2026-09-21.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/notification-current-contract.md](notification-current-contract.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/notification-handoff-2026-09-20.md](notification-handoff-2026-09-20.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/participant-identity-2026-09-15.md](participant-identity-2026-09-15.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/place-api-contract-2026-09-12.md](place-api-contract-2026-09-12.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/place-identity-backup-verification-2026-09-12.md](place-identity-backup-verification-2026-09-12.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/place-identity-design-2026-09-11.md](place-identity-design-2026-09-11.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/place-identity-jpa-verification-2026-09-12.md](place-identity-jpa-verification-2026-09-12.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/place-submission-lookup-plan.md](place-submission-lookup-plan.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/rating-api-contract-2026-09-12.md](rating-api-contract-2026-09-12.md) | 현행 필드·구현/서버 상태 수정 |
| [docs/room-participant-design-2026-09-13.md](room-participant-design-2026-09-13.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/sbiz-coordinate-review-2026-09-08.md](sbiz-coordinate-review-2026-09-08.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/screen-contract-handoff-2026-09-11.md](screen-contract-handoff-2026-09-11.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/security-rate-limits-2026-09-23.md](security-rate-limits-2026-09-23.md) | 대조 완료; 기존 현행 내용 유지 |
| [docs/session-handoff-2026-08-31.md](session-handoff-2026-08-31.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/session-handoff-2026-09-07.md](session-handoff-2026-09-07.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/session-handoff-2026-09-20.md](session-handoff-2026-09-20.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/slack-submission-notification-design-2026-09-20.md](slack-submission-notification-design-2026-09-20.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/submission-photo-design-2026-09-11.md](submission-photo-design-2026-09-11.md) | 현행 본문 재정리; 이전 기록 구분 |
| [docs/v5-place-schema-plan.md](v5-place-schema-plan.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [docs/walking-api-2026-09-23.md](walking-api-2026-09-23.md) | 현행 필드·구현/서버 상태 수정 |
| [HELP.md](../HELP.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| [question.md](../question.md) | 학습 기록 보존; 현재 정책 안내 |
| [README.MD](../README.MD) | 현행 본문 재정리; 이전 기록 구분 |
| [src/test/java/com/example/demo/place/awesome-cafe-coverage-experiment.md](../src/test/java/com/example/demo/place/awesome-cafe-coverage-experiment.md) | 실험 조건·숫자 보존; 운영과 구분 |
| [src/test/java/com/example/demo/place/kakao-curated-id-distance-experiment.md](../src/test/java/com/example/demo/place/kakao-curated-id-distance-experiment.md) | 실험 조건·숫자 보존; 운영과 구분 |
| [src/test/java/com/example/demo/place/kakao-place-grid-experiment.md](../src/test/java/com/example/demo/place/kakao-place-grid-experiment.md) | 실험 조건·숫자 보존; 운영과 구분 |
| [src/test/java/com/example/demo/place/seoul-permit-coordinate-pilot.md](../src/test/java/com/example/demo/place/seoul-permit-coordinate-pilot.md) | 실험 조건·숫자 보존; 운영과 구분 |
| [src/test/java/com/example/demo/subway/engine/midpoint-frequency-experiment.md](../src/test/java/com/example/demo/subway/engine/midpoint-frequency-experiment.md) | 실험 조건·숫자 보존; 운영과 구분 |
| [THIRD_PARTY_DATA_LICENSES.md](../THIRD_PARTY_DATA_LICENSES.md) | 현행 상태/이력 구분 및 최신 문서 연결 |
| documentation-audit-2026-09-23.md | 신규 점검표 |

## 검증

ERD 후속 정비까지 반영한 전체53개 Markdown의 상대 파일 링크288개 존재 여부와 코드 블록/접기 태그 짝을 검사해 오류0건을 확인했다. git diff --check도 통과했다. 파일 링크 검사는 외부 URL·실제 서버 접근·모든 Markdown 렌더러의 앵커 동작을 보장하지 않는다. 문서의 경로는 실제 컨트롤러와 보안 필터를 함께 대조했고, 역할 예약만 있는 경로는 미구현으로 분리했다.

DBML을 다시 읽어 V1~V21에서 추출한 테이블·컬럼·타입·NULL·기본값·PK·인덱스·CHECK·FK와 비교해 불일치0건을 확인했다. 21개 마이그레이션의 정비 시작/종료 SHA-256도 일치한다. Chen XML은8쪽·도형108개·연결74개이며 중복 ID·끊긴 참조·도형 겹침·페이지 밖 도형0건이다. 동일 좌표로 만든 미리보기로 전체 배치를 확인했다. dbdiagram 가져오기나 draw.io 앱의 실제 렌더링, 서버 DB와의 실시간 비교는 이번 정적 검증 범위에 포함하지 않았다.

이 점검표가 기록한 문서 점검 당시에는 앱 테스트를 재실행하지 않았다. 이후 목록 placeId 코드 보완의 검증은 현재 시스템 상태 문서를 따른다. 기록된137개 캐시 관련 테스트와35개 보안 관련 테스트 등은 이전 실행 결과다. 기존 작업 트리의 캐시 코드·다른 사용자 변경을 보존했으며 이번 점검으로 소스·DB·배포 설정을 바꾸지 않았다.

앞으로 구현 변경 시 README/현재 상태/API와 해당 기능 계약을 먼저 갱신한다. 날짜별 이력만 위에 계속 덧붙여 현재 본문의 모순을 방치하지 않는다.
