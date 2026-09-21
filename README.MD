> **2026-09-21 AWS 테스트 서버 확인:** 사용자 제공 터미널 결과와 수신 확인에 따라 V19·V20 적용, 알림 테이블 쓰기 권한, RabbitMQ 정상 기동, 실제 Slack Webhook 수신, 알림 플래그 4개 true 및 정상 큐 소비자 1개를 확인했다. 코드의 기본값 false와 서버 설정 true는 구분한다. 최초 활성화 시각은 DB에 보존하는 정책이다. 첫 정기 20시 작업의 생성→소비→완료 기록까지의 전체 검증은 아직 남아 있다. 아래 날짜별 미적용·OFF 기록은 당시 이력이다.

[현재 알림 계약](docs/notification-current-contract.md)

> **2026-09-21 Slack 전송기 구현:** Incoming Webhook 실제 Sender를 추가하고 로컬 HTTP 서버 포함 단위 테스트 56개를 통과했다. 실제 URL 조회·Slack 호출·운영 활성화는 미수행. NOTIFICATION_SLACK_ENABLED도 기본 false다. 다음은 AWS 환경변수/DB 권한/큐 전환 준비와 실제 전송 시점 합의. docs/notification-handoff-2026-09-20.md 참조.

> **2026-09-21 오류 격리 완료:** 처리 예외는 정상 큐 이름 + .dlq에 보관하며 자동 복귀하지 않는다. 종료 중 미완료 메시지는 재전달하고 DB 미완료 작업은 기존 스케줄러가 복구한다. 단위 47개 + DB/큐 통합 15개 + RabbitMQ 8개 = 70개 통과. 실제 Slack·운영 활성화·기존 큐 변경은 미수행, 기본 OFF. 다음은 실제 Slack Sender 구현과 운영 큐 전환 준비. docs/notification-handoff-2026-09-20.md 참조.

> **2026-09-21 자동 실행 연결:** 한국 시간 20시 작업 생성·10분 이내 재시도·다음 날 미통지 제보 재집계 연결 완료. 5초마다 확인하며 V20 발행 예약으로 최소 2분 간격을 보장한다. 단위 46개 + DB/큐 통합 15개 = 61개 통과. V20은 검증 DB에만 적용했다. 실제 Slack·운영 활성화는 하지 않았으며 messaging/consumer/scheduling 모두 기본 OFF. 다음은 오류 메시지 격리. [알림 인수인계](docs/notification-handoff-2026-09-20.md)를 따른다.

> **2026-09-20 알림 작업:** Slack 알림 메시지 전송 틀 설계 중. 실제 Slack 전송·운영 활성화·자동 실행은 미완료이며 기본 OFF다. 현재 구현, 검증 44개, 다음 작업은 [알림 인수인계](docs/notification-handoff-2026-09-20.md)를 먼저 확인한다.

> **2026-09-15 동명이인 허용:** 같은 모임의 닉네임·출발역 중복 허용, 참가자 id로 식별. V15 실제 적용 완료, 모임 추천은 participants·arrivals·worst에 participantId/nickname/station 제공. 과거 닉네임 UNIQUE·약한 엔티티 설명보다 이 합의를 우선한다. 기존 닉네임 정책은 당시 기록이며 사용자 오답이 아니다. 관련 검증은 docs/participant-identity-2026-09-15.md 참조.

> **2026-09-15 관리자 기본정보 보완 추가:** 승인 요청에 선택 본문(name/roadAddress/latitude/longitude/sourceReference)을 받아 직접 확인 정보와 승인을 한 번에 저장한다. 기존 자동 비교 기록 보존, 기존 장소 좌표 수정 시 역 연결 재계산. DB 컬럼 추가 없음. 자동 테스트 통과, 이번 변경의 실제 DB·서버 적용 검증과 프론트 연동은 미수행. docs/admin-approval-photo-2026-09-15.md의 추가 구현 절이 과거 편집 없는 승인 기록보다 우선한다.

> **2026-09-15 최신 구현:** 관리자 승인·DB 사진 저장·선택 설명을 구현했다. 계약·검증·남은 범위는 [승인·사진 구현 기록](docs/admin-approval-photo-2026-09-15.md)를 우선한다. 외부 저장소는 사용하지 않는다.

# Midpoint Finder — Meetudy Backend

> **2026-09-17 배포·데이터 정책:** AWS에서 관리자가 승인·수정한 장소 정보를 우선한다. 로컬 DB 전체를 서버에 덮어쓰지 않는다. 수동 GitHub Actions 배포 파일을 준비했으며, 실제 Actions 연결·배포 검증 상태와 설정 절차는 [테스트 서버 수동 배포](docs/manual-deployment-2026-09-17.md)를 따른다.

지하철 기반 중간지점 찾기 서비스. 참가자들의 출발역으로 이동시간을 비교하고 주변 장소를 추천한다.
GDGoC DJU 팀 프로젝트이며 아래 상태는 **2026-09-15 기준**이다. 구현·로컬 검증 완료는 프론트 연동·운영 배포 완료와 다르다.

## 현재 사용자 흐름

모임 생성 → 초대코드 직접 입력 또는 대리 입력 → 중간지점 추천 → 장소 확인 → 선택한 장소 하나 공유.

- **확정·재확정 기능은 구현 범위에서 제외했다.** 장소명·장소 링크 공유는 프론트에서 처리하며 별도 공유 API나 결과 저장은 없다. 프론트 공유 구현 완료를 뜻하지 않는다.
- 기존 확정 관련 DB 컬럼·엔티티·조회 호환 필드와 hostToken은 당장 제거하지 않는다. 모임 일시 수정의 필요 여부는 별도 확인 항목이다.
- 신규 코드는 대문자·숫자 고정 6자리. `0/O/1/I`를 제외한 32종이며 기존 10자리 코드·링크는 보존한다.
- 예상 인원 3~8명, 실제 참가자 최대 8명. 추천은 실제 3명부터 가능하며 예상 인원 초과도 8명 이내에서 허용한다.
- 일반 회원·로그인은 없다. 같은 모임에서 닉네임·출발역 모두 중복 가능하며 참가자 ID로 구분한다.

## 구현·검증 상태

| 영역 | 현재 상태 |
|---|---|
| 지하철 계산 | 부팅 시 APSP 사전 계산, 요청은 메모리 표 조회. minimax 추천·참가자별 시간·편차 제공 |
| 모임 생성·조회 | 구현. 6자리 코드 생성, 기존 코드 조회 호환, 생성 응답에서만 hostToken 반환 |
| 참가자 추가·삭제 | 구현. 모임 행 잠금으로 동시 추가 최대 8명 보장, 다른 모임 참가자 삭제 차단, 삭제 성공은 본문 없는 204 |
| 대리 입력 일괄 생성 | 모임+참가자 3~8명을 한 트랜잭션으로 저장. 실패 시 전체 롤백. 재전송 중복 방지는 미구현 |
| 모임 추천 | 저장 참가자로 기존 계산 서비스 재사용. 기본 후보 5개·간격 480초, 3명 미만 400 |
| 장소 검색·추천 | 자체 승인 장소와 Kakao 실시간 결과 병합. 역 주변 800m, 시설 확인 장소 우선, 자동 반경 확대 없음 |
| 공통 장소 식별 | 정식 Flyway V13·JPA 조회 전환 완료. 자체 장소 39곳·공통 ID 39개·역 연결 86건 보존. 기존 Kakao ID 컬럼 유지 |
| 장소 제보 | 검색·접수·요청 내 공공데이터 비교 연결 완료. JPEG DB 저장·선택 설명 접수 구현, 공통 ID 직접 접수 등 통합 확장은 후속 |
| 관리자 | 세션 로그인·로그아웃·CSRF·역할 검사·5회 실패/15분 잠금·제보 반려 구현 |
| 관리자 계정 | 개발 DB에 ACTIVE/SUPER_ADMIN 1개 발급, 실제 로그인·권한 조회·로그아웃 확인. 운영 계정 발급과는 별개이며 자격증명은 문서에 기록하지 않음 |
| 관리자 검수 | 대기 기본·상태 필터·페이지 목록과 상세 조회 구현·실제 검증. 편집 없는 승인·반려 구현 |

동명이인 허용 변경 후 모임·관리자 관련 자동 테스트 **63개 통과**. 실제 동시 참가자 추가, 일괄 저장 실패 시 롤백, 삭제, 모임 추천 결과 일치를 검증했다. 6자리 형식과 기존 코드 호환은 자동 테스트로 확인했다. 검증용 모임·참가자는 정리했다.

## API

| 메서드 | 경로 | 용도 |
|---|---|---|
| POST | `/api/rooms` | 모임 생성 |
| POST | `/api/rooms/with-participants` | 대리 입력 일괄 생성 |
| GET | `/api/rooms/{code}` | 코드로 모임·참가자 조회 |
| POST | `/api/rooms/{code}/participants` | 참가자 추가 |
| DELETE | `/api/rooms/{code}/participants/{id}` | 참가자 삭제 |
| GET | `/api/rooms/{code}/midpoints` | 저장 참가자의 중간지점 추천 |
| GET | `/api/midpoints` | 출발역을 직접 전달하는 확인용 추천 |
| GET | `/api/stations/{stationName}/places` | 역 주변 장소 추천 |

관리자·제보·역 검색 및 오류·응답 계약은 [API 명세](docs/api.md)를 따른다. Swagger는 실행된 코드만 표시한다.

## 다음 작업

1. 관리자 화면과 사진 업로드·승인 흐름 프론트 연동. 기존 장소 수정·반려·동시 승인 HTTP 검증 보강.
2. 프론트와 추천 결과의 닉네임 연결 확인. 추천 응답의 participantId·nickname·station에 맞춰 프론트 응답 타입과 결과 연결을 수정한다.
3. 공통 placeId 직접 접수·facility_report 이전, 익명 별점, 도보 및 유형·필터 확장.
4. 배포·전체 연동, 공개 API 요청량 제한, 초대코드 조회 시도 제한, 링크 수명·만료 활성화, 운영 계정 발급.

## 기술 스택과 원칙

Java 25 · Spring Boot 4.1.0 · Gradle 9.5.1 · MySQL 8.0 · JPA · Flyway · SpringDoc 3.1.0.

- 경로 계산은 메모리에서만 수행한다. `subway.engine`은 Spring/JPA에 의존하지 않는 순수 Java다.
- 노드 키는 역명:노선이며 같은 역의 승강장은 환승 간선으로 묶는다. 동명이역을 이름만으로 합치지 않는다.
- 비용 모델이 바뀌면 APSP 표를 다시 만든다. 참가자 채점 기준만 바뀌면 같은 표를 재사용할 수 있다.
- JPA는 `ddl-auto: validate`. 적용한 마이그레이션은 수정하지 않는다.
- 업무 응답은 `ApiResponse<T>`, 오류는 `BusinessException(ErrorCode)`. 참가자 삭제 성공은 본문 없는 204다.
- DB UNIQUE가 유일성의 최종 판정자다. 코드 생성은 SecureRandom을 사용한다.
- 비밀번호·API 키·토큰은 저장소에 넣지 않는다. 관리자 비밀번호는 BCrypt 해시만 저장한다.

## 로컬 실행·검증

프로젝트 루트에서 실행한다. 기존 `.env`를 덮어쓰지 말고 환경변수 예시와 로컬 계정을 먼저 확인한다.

```powershell
docker compose up -d
.\gradlew.bat bootRun
```

- DB 호스트 포트는 기본 3307. `bootRun`은 `.env`를 읽어 런타임 환경변수로 전달한다. IntelliJ 직접 실행은 환경변수를 별도로 설정한다.
- 현재 Flyway 자동 실행은 OFF이며 별도 `.env.migration`과 `dbMigrate`로 적용한다. 새 DB는 런타임·마이그레이션 계정을 준비한 뒤 정식 마이그레이션을 실행한다. 기존 데이터가 든 볼륨은 삭제하지 않는다.
- DB 적용: `.\gradlew.bat dbMigrate`. AWS 테스트 서버 확인 버전 V20(로컬 DB 적용 상태와 구분). 계정 권한 준비는 `scripts/provision-db-accounts.ps1` 참조.
- Swagger: `http://localhost:8080/swagger-ui.html`, OpenAPI: `http://localhost:8080/v3/api-docs`.
- 모임/보안 테스트: `.\gradlew.bat test --tests 'com.example.demo.meeting.*' --tests 'com.example.demo.admin.*'`.
- 휴대폰의 localhost는 PC가 아니다. 개발 PC의 LAN 주소를 사용한다. 운영 CORS 주소와 관리자 쿠키·CSRF 처리는 배포 전에 확인한다.
- `ROOM_STORAGE_TTL`은 생성 시 expires_at 계산값이다. 개발용 1일은 운영 수명 합의가 아니다. 만료 차단·자동 정리는 기본 OFF다.
- 역 연결 재구축은 명시적으로 `--app.place.rebuild-station-links=true`를 사용한다. 관리자 쓰기와 동시에 실행하지 않는다.

## 문서

- [API 명세](docs/api.md) · [모임·참가자 합의와 검증](docs/room-participant-design-2026-09-13.md)
- [ERD](docs/erd.md) · [DBML](docs/erd.dbml) · [Chen](docs/erd-chen.drawio)
- [통합 제보·사진 설계](docs/submission-photo-design-2026-09-11.md) · [디자인 논의](docs/design-discussions.md)
- [관리자 보안 검토](docs/admin-security-review-2026-09-10.md)

날짜가 붙은 과거 문서는 당시 기록이며 최신 합의와 다를 수 있다. 목표 ERD의 확장 항목을 실제 DB 적용 완료로 해석하지 않는다. 개인 학습 기록·AI 지침·실험 자료는 Git 공유 대상에서 제외한다.

## 데이터 출처

지하철 역·구간은 자체 ETL을 사용하며 서울 열린데이터광장·레일포털·GTX-A 자료를 참고한다. 자체 장소 시드와 공공데이터 보조 검증, Kakao 실시간 장소 정보는 각각의 출처·사용 조건을 구분한다. 외부 리뷰 본문·이미지·검색 요약문은 저장하지 않는다. 미개통 구간을 개통된 것으로 계산하지 않는다.

관리자 목록·상세 API 응답과 검증 범위: [2026-09-15 조회 계약](docs/admin-submission-query-2026-09-15.md).
