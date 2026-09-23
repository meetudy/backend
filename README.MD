# Midpoint Finder — Meetudy Backend

참가자들의 출발역으로 지하철 이동시간을 비교하고 중간지점과 주변 장소를 추천하는 GDGoC DJU 팀 프로젝트다.

**2026-09-24 기준:** [현재 시스템 상태](docs/current-system-status.md)에서 로컬 구현·AWS 확인·남은 작업을 구분한다. 과거 실험 수치는 당시 결과이며 현재 서비스 데이터 수나 성능 보장이 아니다.

V23에서 기존 API를 유지하면서 소스 기준 **17→13개 테이블**로 정리했다. [구현·검증·배포 조건](docs/schema-simplification-v23-2026-09-24.md). 개발/AWS DB 적용은 별도이며 공공데이터 비교·모임 호환 필드·content API는 유지한다.

## 현재 기능

- 모임 생성·조회, 참가자 단건 추가/삭제, 전원 대리 입력 일괄 저장, 저장 참가자의 중간지점 추천.
- 예상 인원 3~8명, 실제 최대 8명, 추천 최소 3명. 닉네임·출발역 중복을 허용하고 참가자 ID로 구분한다.
- 자체 승인 장소와 역 중심 800m 카카오 카페 검색 결과 병합, 공개 상세·도보 조회, 익명 별점 저장/수정·내 점수 조회.
- 카카오 ID 기반 신규/수정 제보, JPEG 사진·설명 DB 저장, 관리자 목록·상세·승인/반려 및 선택 기본정보 보완.
- 관리자 세션·CSRF·역할 검사·로그인 실패 잠금. 정기 제보 Slack 알림과 별도 ERROR 로그 Slack 알림.
- 역 주변 검색의 수집 완료 후 1분 캐시. 최대 256개 검색 영역, 같은 키 동시 로딩 공유. **로컬 구현 완료, AWS 배포 미확인.**

확정·재확정 API는 범위에서 제외했으며 장소 하나 공유는 프론트 역할이다. 기존 hostToken·확정 컬럼은 호환 목적으로 보존한다. 초대 화면은 MVP 제외 가능성이 있으나 기존 코드 생성·조회 API는 유지한다. 일반 회원·로그인은 없다.

## 배포와 확인 범위

| 항목 | 확인 상태 |
|---|---|
| 스키마 | 소스 V1~V23, 13개 테이블. V22·V23은 AWS 미적용, AWS 확인은 V21까지 |
| 상세·도보·별점 | AWS HTTPS 상세/도보 200, 별점 4→5 수정 및 내 점수 조회 200, 평가 수 1 유지 |
| Nginx 보호 | 앱 127.0.0.1:8080, 로그인·제보 POST IP별/전체 제한 429 및 zone 로그 확인 |
| 정기 알림 | AWS 활성화·소비자 1개·Webhook 수신 확인. 첫 20시 작업 생성→완료 기록 검증은 남음 |
| ERROR 알림 | AWS 활성화 및 별도 Java 시험 프로세스 Slack 수신 확인. 실행 중 API JVM 실제 장애 전체 경로는 미검증 |
| 프론트 | 전체 연동 완료로 간주하지 않음. 사진·보완 승인·별점·도보 연결 확인 필요 |

서버 검증은 사용자가 제공한 출력·수신 보고 기준이다. 이번 문서 점검에서 배포하거나 서버를 재조회하지 않았다. 알림의 코드 기본값 false와 AWS 설정 true를 구분한다. AWS 관리자가 검수한 장소 정보를 로컬 덤프로 덮어쓰지 않는다.

## 다음 작업

1. **추가된 목록 placeId 배포·프론트 반영:** 자체 sourceId와 공통 placeId를 구분한다. 로컬 구현은 완료됐으며 DB 변경은 없다.
2. 프론트 상세·도보·별점·사진/관리자 승인 연결, 캐시 배포 후 쿼터 측정, 첫 정기 알림 완료 기록 확인.
3. 공통 placeId 직접 제보, V22·V23 배포, 보안 후속 점검, 저장 공간 감시·보관 정책. 유형·대화 가능 확장은 요청 시 재검토한다.

## 기술 스택과 원칙

Java 25 · Spring Boot 4.1.0 · Gradle 9.5.1 · MySQL 8.0 · JPA · Flyway · SpringDoc 3.1.0 · RabbitMQ · Caffeine.

- 지하철 엔진은 순수 Java. 부팅 시 APSP를 계산하며 요청 중 경로 탐색을 위해 DB를 조회하지 않는다.
- 같은 역은 환승 간선으로 묶는다. 비용 모델 변경은 APSP 재계산, 참가자 채점 기준 변경은 표 재사용이 가능하다.
- JPA는 ddl-auto:validate. 마이그레이션은 별도 계정으로 실행하고 이미 적용한 SQL은 수정하지 않는다.
- 업무 JSON은 ApiResponse, 오류는 BusinessException/ErrorCode. 삭제 성공 204·JPEG 바이트·상태 확인 경로·Nginx 오류는 예외다.
- 비밀번호·키·토큰은 비밀 설정으로 관리한다. 관리자 비밀번호는 BCrypt, 예측 불가능한 코드는 SecureRandom을 사용한다.

## 로컬 실행

기존 환경변수 파일과 DB 볼륨을 보존한다. 새 DB는 계정 준비와 마이그레이션을 마친 뒤 앱을 시작한다.

```powershell
docker compose up -d
.\gradlew.bat dbMigrate
.\gradlew.bat bootRun
```

- 기본 로컬 DB 포트 3307. bootRun은 .env, dbMigrate는 별도 .env.migration 설정을 사용한다. IntelliJ 직접 실행에는 환경변수를 별도로 설정한다.
- Flyway 앱 자동 실행은 OFF다. 계정 준비는 scripts/provision-db-accounts.ps1 및 [배포 문서](docs/manual-deployment-2026-09-17.md)를 따른다. 실제 계정·권한 확인 없이 명령을 실행하지 않는다.
- Swagger: `http://localhost:8080/swagger-ui.html`, OpenAPI: `/v3/api-docs`.
- 일반 검증: `.\gradlew.bat test`. DB·RabbitMQ·실제 외부 API를 쓰는 external 태그 검증은 별도 명시 실행이다. 과거 테스트 수치를 이번 재실행 결과로 취급하지 않는다.
- 방 만료 차단·자동 정리는 기본 OFF. 개발용 1일 TTL은 운영 수명 합의가 아니다.
- 자체 장소의 800m 거리는 현재 공개 좌표로 요청 시 계산한다. 역 연결 저장·재구축 옵션은 제거했다.
- V23 격리 DB 검증은 `schemaDbCheck`이며 전용 MySQL 3311에서만 실행한다. 개발 DB 마이그레이션과 구분한다.

## 문서

[API](docs/api.md) · [현재 상태](docs/current-system-status.md) · [도메인](docs/domain.md) · [ERD](docs/erd.md) · [문서 점검 목록](docs/documentation-audit-2026-09-23.md)

[모임](docs/room-participant-design-2026-09-13.md) · [장소](docs/place-api-contract-2026-09-12.md) · [별점](docs/rating-api-contract-2026-09-12.md) · [사진·승인](docs/admin-approval-photo-2026-09-15.md) · [보안](docs/security-rate-limits-2026-09-23.md) · [캐시](docs/kakao-nearby-cache-2026-09-23.md) · [알림](docs/notification-current-contract.md)

현행 [DBML](docs/erd.dbml)과 [Chen 도식](docs/erd-chen.drawio)은 V1~V23의 13개 테이블 기준이다. DBML은 전체 물리 구조, Chen 한 캔버스는 주요 속성과 관계를 담는다. ERD 하단의 접힌 과거 설계와 구분한다. [데이터 출처와 라이선스](THIRD_PARTY_DATA_LICENSES.md)는 고정된 원출처·변경 표시를 보존한다.
