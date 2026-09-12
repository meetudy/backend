> **2026-09-13 참가자 단건 추가 검증 완료:** POST /api/rooms/{code}/participants 구현·런타임 INSERT 권한 적용·서버 실행 완료. 모임/보안 테스트 33개 통과. 실제 7명+2개 동시 요청에서 1개만 성공, 빈 방+12개 요청에서 8개만 성공, 닉네임 중복 동시 요청은 1개만 저장. 검증용 모임 3개·참가자 17개 정리 완료. 대리 입력 일괄 생성은 후속.
> **2026-09-12 공통 식별 V13 적용 완료:** 새 복원 DB의 정식 Flyway 검증 후 원본 V13 적용·JPA validate·최신 서버 실행·실제 검색/추천 HTTP 200 확인. 자체 장소 39곳·공통 ID 39개·역 연결 86건, 기존 데이터 보존. 기존 카카오 ID 컬럼은 유지한다. docs/place-identity-jpa-verification-2026-09-12.md 참조.

# Midpoint Finder — Backend

> 제보·사진 목표 구조 반영: [통합 설계](docs/submission-photo-design-2026-09-11.md). ERD/DBML과 Chen 확장 페이지는 목표이며 실제 DB/JPA는 변경하지 않았다.

> 공통 장소 식별 ERD 확장 시작: [설계](docs/place-identity-design-2026-09-11.md). DBML/Mermaid는 목표 구조, Chen 5쪽은 확장 관계다. DB/JPA는 V11이며 마이그레이션 미적용.

> **2026-09-11 시안 검토 후속:** 모임·후보 5개·프론트 필터·내부 상세 지도·제보 검수·기기 내 찜·익명 별점·관리자 화면의 목표 계약을 정리했다.
> 구현 완료 표시와 구분하며, 남은 세부 설계와 역할 분담은 [화면 계약 인수인계](docs/screen-contract-handoff-2026-09-11.md)를 따른다. 라이선스 화면은 프론트 담당이며 전용 API는 없다.

> **2026-09-11 화면 계약:** 홈·참여 방식·모임 정보 화면 합의 반영. 예상 인원 3~8명, 실제 참가자 최대 8명.
> 모임 생성의 예상 인원 3~8명 검증과 V12 DB CHECK 적용 완료(2026-09-12). 실제 참가자 최대 8명 검증은 참가자 추가 API 구현 시 적용한다.
> 화면 흐름과 저장 시점: [API 명세](docs/api.md#4-모임-room-), [디자인 논의](docs/design-discussions.md).

> **2026-09-11:** V11 실제 적용·JPA validate·앱 부팅 완료. 반려 및 조회 보조 테이블의 런타임 DML 권한 보완.
> 공공데이터 비교 로직과 조회 Repository 추가. 접수 후 자동 실행·관리자 승인 연결은 아직 남아 있다.
> 제출 요청 안에서 제한 시간 비교하는 방식으로 합의했다. 아래 9월 10일 기록보다 이 상태를 우선한다.
> [9월 11일 검증 및 남은 작업](docs/development-status-2026-09-11.md).

> **9월 11일 후속:** 접수 커밋 → 요청 내 공공데이터 비교 → 별도 결과 저장 연결 완료.
> comparison 선택 입력과 SBIZ_LOOKUP_DISTRICT_CODES 설정 필요. 지역 미설정/구형 요청은 수동 확인으로 접수.
> 실제 연수구 단일 지역 MATCHED·기존 요청 NEEDS_REVIEW 및 원본 PENDING 보존 검증. 관리자 승인은 아직이다.

> **2026-09-10 개발 체크포인트:** 관리자 등급·로그인 실패 제한·장소 제안 반려 API 구현.
> 공공데이터 자동 조회는 V11 SQL/엔티티와 조회 클라이언트까지만 작성했고, 접수 후 실행은 아직 미연결이다.
> V11 실제 적용·JPA validate는 미검증이다. 최신 엔티티로 부팅하려면 V11 적용이 필요하며,
> 현재 Flyway 자동 실행은 OFF여서 별도 `dbMigrate`를 사용한다. 이 커밋은 배포 완료본이 아니다.
> **완료/미완료·실행 조건·다음 순서:** [개발 진행 보고서](docs/development-status-2026-09-10.md).

> **현재 상태 · 2026-09-10**: Flyway V10 적용. 승인 장소 39곳 중 좌표 37곳, 역 연결 86건.
> 장소 추천·제안 검색/접수·모임 생성/조회·관리자 세션 인증을 구현했다.
> 관리자 role(REVIEWER/OPERATOR/SUPER_ADMIN), 매 요청 권한 검사, 5회 실패/15분 잠금 적용.
> 장소 제안 반려는 구현했고, 승인/시설 수정·운영 계정 발급·모임 참가자/추천/확정 API는 아직 미구현이다.
> 관리자 역할 컬럼은 사용자 승인 예외이며, 세션·실패 횟수는 메모리 저장이다.

문서: [API](docs/api.md) · [ERD](docs/erd.md) · [DBML](docs/erd.dbml) · [Chen](docs/erd-chen.drawio) · [도메인](docs/domain.md) · [보안 및 잔여 작업](docs/admin-security-review-2026-09-10.md).

아래 날짜별 상태는 작업 당시 기록이며 위 현재 상태를 우선한다.
> **관리자 인증:** 세션 로그인·로그아웃·CSRF·로그인 상태 조회 구현. 관리자 영역만 세션 사용. 실제 운영 계정 발급과 승인·반려 API는 후속 단계. [연동 명세](docs/api.md).

> **사용자 제안 접수:** `POST /api/place-submissions` 구현·실제 DB/Swagger 검증 완료. 카카오 ID·링크와 시설 최소 1개를 받고 승인 대기로 저장한다. 제안용 검색 GET /api/place-submissions/search도 구현·실제 카카오 응답 검증 완료. 관리자 승인 API는 후속 단계다.

> **2026-09-09 추가:** V8 좌표 보완 적용 완료. 승인 39곳 중 좌표 37곳, 역 연결 86건. 신규 5곳 추천 API 노출 검증. [검증 기록](docs/sbiz-coordinate-review-2026-09-08.md).



> **2026-09-07 갱신:** V7로 초기 후보 39곳 승인 완료, 자체 장소 ACTIVE 39곳(좌표 30곳).
> 추천 규칙은 직선거리 800m·시설 정보 우선·자동 반경 확대 없음으로 합의했다.
> 추가 DB 속성은 만들지 않는다. 역사 내부 여부 분류 제안은 철회했다.
> 역 연결·800m 공개 장소 조회 구현 및 실제 DB 검증 완료(77건). 명시적 재구축 방식이며
> 시설 정렬·Kakao 병합·장소 API까지 구현했다. 실제 왕십리 요청 47곳(자체 2 + Kakao 45),
> Swagger UI/JSON 동작 확인. [API 명세](docs/api.md) 참고.
> 아래 9월 1일 표의 PENDING 상태는 승인 전 기록이다. Git 초기화는 9월 2일 완료했다.

모임 생성 `POST /api/rooms`와 조회 `GET /api/rooms/{code}`를 구현했다.
참가자 입력·모임 기준 추천·확정 API는 다음 단계다. 로컬 개발의 `app.room.storage-ttl=1d`는
기존 만료 필드용 임시값이다. 만료 차단·자동 삭제 기능은 기본 OFF로 준비했다. 운영 생성에는 별도 설정이 필요하다.

만료 설정(기간은 팀 합의 후 설정):

- `ROOM_STORAGE_TTL`: 생성 시 expires_at 계산 기간. 기존 행에는 소급 반영되지 않는다.
- `ROOM_EXPIRATION_ENABLED`: 기본 false. true면 만료 조회를 410으로 차단한다.
- `ROOM_CLEANUP_ENABLED`: 기본 false. true이면 차단 ON과 명시적 `ROOM_CLEANUP_RETENTION`이 필요하다.
- `ROOM_CLEANUP_RETENTION`: 만료 이후 삭제까지 유예기간. 기본값 없음. 0은 즉시 삭제 대상이라는 뜻이다.
- `ROOM_CLEANUP_CRON`: 기본 매시간 정각 검사, Asia/Seoul. 만료 기간과는 별개다.

자동 삭제는 room과 그 참가자를 함께 삭제한다. 삭제 후에는 조회가 404다.
개발용 임시 만료값을 검토하기 전에는 켜지 않는다. 향후 참가자 변경·추천·확정에도 같은 만료 검사를 연결해야 한다.

장소 추천 최초 실행 시 V7 적용 후 역 연결을 한 번 생성한다:

```powershell
.\gradlew.bat bootRun --args="--app.place.rebuild-station-links=true"
```

이후에는 평소처럼 실행한다. 승인 장소 좌표가 변경되면 재구축이 필요하며, 관리자 쓰기 작업과
동시에 실행하지 않는다. 재구축은 기존 연결을 갱신하고 불필요한 연결을 제거한다.

지하철 기반 중간지점 찾기 서비스 (GDGoC DJU 팀 프로젝트) 백엔드.

- Java 25 · Spring Boot 4.1.0 · Gradle 9.5.1 · MySQL 8.0 · JPA · Flyway · SpringDoc(OpenAPI) 3.1.0
- 핵심: 자체 구축 지하철 그래프 → 부팅 시 APSP(전체 쌍 최단시간) 사전계산 → 요청 시 O(1) 조회로 minimax 중간지점 산출

> **문서 규칙** — 이 README 는 *현재 동작하는 것* 을 적는다. 아직 없는 것은 "목표" 로 따로 표시한다.
> 프론트 연동은 [`API 명세`](./docs/api.md)에서 시작한다. 구현됨과 미구현 상태를 구분해 표시했다.
> 팀 개발 규칙은 아래 **규칙**, 제품 결정은 [`디자인 논의`](./docs/design-discussions.md)를 참고한다.
> 개인 학습 기록·AI 작업 지침·실험 코드와 보고서는 로컬에 보관하며 Git 공유 대상에서 제외한다.

---

## 현재 상태 (2026-09-01)

| 항목 | 상태 |
|---|---|
| MySQL · Flyway · JPA `validate` | ✅ Docker 호스트 3307, Flyway **v6**, 실제 부팅 검증 완료 |
| 지하철 데이터와 APSP | ✅ 801 노드 / 1,900 간선 / 659개 역 그룹 / 도달 불가 0쌍 |
| 엔진 검증 | ✅ 속성 테스트 · 골든 테스트 · 채점 기준 실험 완료 |
| 확인용 API | ✅ `/api/subway/stations`, `/distance`, `/api/midpoints` |
| 설계 문서 | ✅ 2026-09-01 V5 — 익명 신규 장소 제안 · 관리자 승인 · 자체 장소 · 시설 수정 · 역 직선거리 반영 |
| 현재 적용 스키마·엔티티 | ✅ Flyway V2~V6와 V5 엔티티 5개, `Room` 공통 장소 스냅샷 매핑 완료 |
| V5 장소 스키마 | ✅ 신규 5개 테이블과 `room` 공통 장소 스냅샷 컬럼 적용. 레거시는 안전한 전환을 위해 유지 |
| 예상 인원 | ✅ V3, `expected_participant_count >= 3` DB 제약 |
| 모임 예정 일시 | ✅ V4, `scheduled_at` 선택값·표시 및 공유 전용 |
| Room API | 🔶 명세 완료, 컨트롤러·서비스 미구현 |
| 위치 입력 보조 | 🔶 주소/현재 위치 → 가까운 역 최대 2개로 설계 |
| 장소 추천 | 🔶 V6로 GitHub 후보 39곳을 `place_submission(PENDING)`에 적재. 공식 브랜드 안내 기반 Wi-Fi 힌트는 할리스·폴바셋부터 구현. 인천·경기 9곳 좌표와 혼합 API는 미구현 |
| 프론트 통합·CORS | 🔶 개발용 Expo Web CORS 완료. 실제 프론트 연동·운영 주소 설정은 미검증 |
| git 초기화 | ❌ 아직 `git init` 안 함 |

최근 부팅 검증:

```text
Successfully validated 6 migrations
Successfully applied V6 — schema version v6
SubwayGraph built: 801 nodes, 1900 edges
StationIndex built: 659 stations
ShortestPathTable: unreachable pairs 0
Started DemoApplication
```

### 2026-08-26~31 제품 결정

- 예상 인원 3~8명, 실제 참가자 3~8명부터 추천(2026-09-11 계약; 모임 상한 검증 구현 예정)
- 주소·현재 위치는 가까운 지원 역 최대 2개 중 하나를 선택
- 후보 지도 선은 실제 경로가 아닌 시각적 연결선
- 장소 사진·별점은 MVP에서 별점 제거와 카테고리 기본 이미지 사용 제안
- awesome-cafe 수도권 31개와 Cafe & Cowork에서 `closed: true` 표시가 없는 카페 14개를 정규화. 폐업이 확인된 awesome-cafe 6개는 제외하고, 나머지 39개는 V6에서 `place_submission(PENDING)`으로 적재해 상위 15개 역부터 검수
- 도서관·코워킹스페이스는 제외하고 일반 카페만 다룸. 두 GitHub 출처 사이 동일 장소는 0개
- 2026-08-31 영업 상태 재조사와 사용자 확인 완료: 최근 근거 24곳·Kakao 등록 15곳·폐업 6곳·미확인 0곳
- 검수 후보 39곳의 현재 상호를 정규화 파일에 병합하고, 서울시 일반·휴게음식점 인허가 원본으로 awesome-cafe 서울 후보 16곳의 최신 공공 주소·좌표를 보완. 인천·경기 9곳은 전국 공개파일 확보 후 보완
- Flyway V6로 검수 후보 39곳을 `SYSTEM/GITHUB/PENDING` 제출로 적재. 좌표 있음 30곳·없음 9곳이며 폐업 6곳은 DB에 넣지 않음
- 소상공인 상가정보는 기본정보 보조, Daum 검색은 검수 URL 탐색에만 사용
- TourAPI·Foursquare·OSM은 MVP 수집원에서 제외
- Kakao Local API 결과는 실시간 후보로만 사용하고 자체 장소 원본으로 영구 저장하지 않음
- 승인된 시설 현재값은 `curated_place`, 승인 전 부분 제보는 `facility_report`로 분리
- 익명 사용자는 계정 없이 `place_submission(PENDING)`으로 새 카페와 시설값을 제안하고, 관리자 승인 후 자체 장소로 전환
- 시설의 `UNKNOWN`과 제보에서 답하지 않은 `NULL`을 구분
- 익명 입력은 `submitter_type=ANONYMOUS`, 자동 수집은 `SYSTEM`, 원출처는 최소 `source_type`으로 분리. 원문·사진·검색 요약은 저장하지 않음
- 회원가입과 개인 찜은 MVP 제외 제안
- 방장은 `hostToken`으로 재확정 가능하며 이력은 저장하지 않음
- 모임 일시는 표시·공유에만 사용하고 경로·영업시간 계산에는 반영하지 않음

상세 근거와 합의 상태는 [`docs/design-discussions.md`](./docs/design-discussions.md)를 기준으로 한다.

---

## 2026-08-23 기록 (당시 M1 완료 / M3 진행 중)

| 영역 | 상태 |
|---|---|
| Gradle wrapper 9.5.1 | ✅ |
| `docker compose up -d` → MySQL 8.0 (호스트 **3307**) | ✅ `healthy` 확인 |
| `./gradlew bootRun` → `/swagger-ui.html` | ✅ |
| **앱 → MySQL 커넥션** | ✅ `HikariPool-1 - Added connection` / `Database dialect: MySQLDialect` |
| `application.yml` + `application-local.yml` + 프로파일 | ✅ |
| JPA · MySQL 드라이버 | ✅ Hibernate 7.4.1 · HikariCP 7.0.2 · mysql-connector-j 9.7.0 |
| `./gradlew test` | ✅ 엔진 테스트 전부 통과. `contextLoads` 만 `@Disabled` — M1 부터 부팅에 DB 가 필요해졌다 (→ question.md Q16) |
| **Flyway → V1 적용** | ✅ 빈 DB → 801 노드 / 1,900 간선 / `flyway_schema_history` v1 |
| **`ddl-auto: validate`** | ✅ 엔티티 컬럼 12개를 부팅 때 실제로 대조한다 |
| **`subway.engine` (순수 Java)** | ✅ `SubwayGraph` · `StationIndex` · `DijkstraSolver` · `CostModel` · `MidpointScorer` · `ShortestPathTable` |
| **APSP 빌드** | ✅ 658역 × 658역 **325ms**, 도달 불가 0쌍 |
| **`StationNode` · `StationEdge` 엔티티 + Repository** | ✅ `validate` 가 컬럼 12개 대조 통과 |
| **`SubwayGraphConfig` (빈 등록)** | ✅ DB → SubwayGraph → StationIndex → ShortestPathTable |
| **공통 응답 레이어** | ✅ `ApiResponse` · `ErrorCode` · `BusinessException` · `GlobalExceptionHandler` |
| **`/api/midpoints`** | ✅ minimax 중간지점. `limit`·`minGapSeconds` 파라미터 (§9-4 미확정이라 열어둠) |
| **`/api/subway/distance`, `/stations`** | ✅ 엔진 직접 조회 · 역명 검색 |
| **동명이역 처리** | ✅ 양평 분리 (658 → 659역). 이름이 아니라 환승 연결성으로 묶는다 (→ Q18) |
| **속성 테스트** | ✅ 전치 일관성 432,964쌍 · 비대칭 46.3% · 최대 환승 4회 |
| 골든 테스트 (실측 대조) | ❌ M3. 케이스 3개는 교체 필요 (→ Q12) |
| WebClient 의존성 | ✅ Boot 4 `spring-boot-starter-webclient` |
| `place` 패키지 | 🔶 Kakao 클라이언트·적합도 분류, 혼합 서비스는 미구현 |
| git 저장소 | ❌ **아직 `git init` 안 됨** |

**M1 완료.** 부팅 로그로 확인되는 것:
```
CostModel: ×1.5+120초 (§9-2 팀 확정 전 잠정값)
SubwayGraph built: 801 nodes, 1900 edges
StationIndex built: 658 stations (from 801 nodes)
ShortestPathTable built in 325ms — 658 x 658 stations, unreachable pairs: 0
```
**엔진은 돌고 API 로 확인 가능하다. 아직 모르는 건 "실제로 맞나" 다** — 실측 대조(M3)가 남았다.
아래 "목표 구조" 는 M5 완료 시점의 모습이다.

---

## 빠른 시작

```bash
# 1. 환경변수 — .env.example 을 복사해 비밀번호를 채운다
cp .env.example .env

# 2. MySQL (호스트 3307 에 바인딩. 로컬 mysqld 가 3306 을 점유 중이라 회피)
docker compose up -d

# 3. 실행 (IntelliJ 또는)
#    첫 부팅 때 Flyway 가 V1__init_subway.sql 을 실행해 역 801개 / 간선 1,900개를 넣는다.
#    SQL 을 손으로 넣을 필요 없다. 그만큼 첫 부팅만 몇 초 더 걸린다.
./gradlew bootRun

# 4. 확인
#    http://localhost:8080/swagger-ui.html
#    http://localhost:8080/v3/api-docs   (OpenAPI JSON, 프론트 타입 자동생성용)
```

`.env` 항목: `MYSQL_PORT`, `MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`.
`KAKAO_API_KEY`는 Kakao 장소 실험과 M5 실행에 필요하며 `.env`에만 넣는다. 실제 키는 문서·로그에 남기지 않는다.

### Expo 프론트 연동과 CORS

- Expo Go의 Android/iOS 네이티브 요청은 브라우저가 아니므로 CORS 검사를 받지 않는다.
- Expo Web은 브라우저에서 실행되므로 CORS 검사를 받는다. `local` 프로필은 `localhost`,
  `127.0.0.1`, 사설 IPv4 대역(`10/8`, `172.16/12`, `192.168/16`)의 HTTP origin과 임의 포트를 허용한다.
- 실제 휴대폰에서는 `localhost`가 PC가 아니라 휴대폰 자신을 가리킨다. 백엔드 주소는
  `http://<백엔드 PC의 LAN IP>:8080`처럼 지정해야 한다.
- 운영 프로필은 기본적으로 어떤 cross-origin 요청도 허용하지 않는다. 배포할 때만
  `CORS_ALLOWED_ORIGIN_PATTERNS=https://실제-프론트-도메인`을 지정한다. 여러 주소는 쉼표로 구분한다.
- 현재 쿠키 인증을 사용하지 않으므로 `allowCredentials(false)`다. CORS는 인증 기능이 아니며,
  방장 전용 변경의 `hostToken` 검증은 서비스/API에서 별도로 수행한다.

> **DB 는 직접 만들지 않는다.** 스키마와 초기 데이터는 `src/main/resources/db/migration/`
> 의 마이그레이션이 전부 갖고 있고, 앱이 뜰 때 Flyway 가 알아서 적용한다.
> 마이그레이션이 추가된 브랜치를 pull 해도 다음 부팅에 자동으로 반영된다 — 할 일이 없다.
>
> 처음부터 다시 만들려면 볼륨째 지우고 다시 띄운다:
> ```bash
> docker compose down -v && docker compose up -d && ./gradlew bootRun
> ```

> **`docker compose` 는 반드시 이 디렉토리(`demo/`)에서 실행한다.**
> 현재 디렉토리에서 `docker-compose.yml` 을 찾기 때문에, 상위 폴더에서 돌리면
> `no configuration file provided: not found` 가 난다. 컨테이너가 없는 게 아니라
> compose 가 어느 프로젝트인지 모르는 상태다. `docker ps` 는 디렉토리와 무관하게 전부 보여준다.

> **`.env` 는 Docker Compose 가 읽는 파일이고, JVM 은 읽지 않는다.**
> `build.gradle` 의 `bootRun` 블록이 `.env` 를 환경변수로 넘겨준다.
> **IntelliJ 초록 실행 버튼은 `bootRun` 을 거치지 않으므로** Run Configuration 의
> Environment variables 에 따로 넣어야 한다.

**목표** — 프론트엔드 전용 전체 스택 실행. `docker-compose.full.yml` 은 아직 없다 (M6).

```bash
docker compose -f docker-compose.full.yml up -d --build
```

---

## Spring Boot 4.x 주의사항

김영한 강의를 포함해 검색되는 자료 대부분이 Boot 3.x 기준이라 아래에서 어긋난다.

- 스타터 이름이 다르다. `spring-boot-starter-web` → **`spring-boot-starter-webmvc`**,
  `spring-boot-starter-test` → **`spring-boot-starter-webmvc-test`**.
- SpringDoc 은 **3.1.0** 을 쓴다. 2.x 는 Boot 3.x 전용이다.
  Spring 소속이 아닌 서드파티라 `dependency-management` 가 버전을 정해주지 않으므로,
  **의존성 중 유일하게 버전을 직접 박는다.**
- **자동설정이 기술별 모듈로 쪼개졌다.** Boot 3.x 는 `spring-boot-autoconfigure` 하나에
  전부 들어 있었지만, Boot 4 는 `spring-boot-flyway`, `spring-boot-jpa` … 로 나뉘어 있다.
  그래서 서드파티 라이브러리는 **본체와 스프링 연결부를 둘 다** 넣어야 한다.
  ```gradle
  implementation 'org.flywaydb:flyway-core'                     // 라이브러리 본체
  implementation 'org.flywaydb:flyway-mysql'                    // MySQL 지원
  implementation 'org.springframework.boot:spring-boot-flyway'  // ← 자동설정. 빠지면 침묵한다
  ```
  마지막 줄이 없으면 **에러 없이 그냥 안 돈다.** 부팅은 성공하고 DB 만 비어 있다.
  (스타터가 아니라 개별 라이브러리를 넣을 때만 해당된다. `spring-boot-starter-data-jpa`
  같은 스타터는 자기 짝을 알아서 끌고 온다.) → question.md Q14
- JDK 25 는 Gradle toolchain 이 `~/.jdks/openjdk-25.0.1` 을 자동 인식한다. 로컬 기본 JDK 가 21 이어도 빌드는 25 로 돈다.

---

## 프로젝트 구조

### 현재 (2026-08-23, M1 완료)

```
demo/
├── build.gradle                       # webmvc · data-jpa · mysql-connector-j · springdoc 3.1.0
│                                      #   + flyway-core · flyway-mysql · spring-boot-flyway
│                                      #   + bootRun 이 .env 를 환경변수로 넘기는 블록
├── docker-compose.yml                 # 로컬 개발용 MySQL만 (호스트 3307)
├── README.MD                          # 실행 방법 · 팀 개발 규칙 · 현재 상태
├── docs/api.md                        # 프론트 연동 명세 (구현 여부 표시)
│
├── src/main/resources/
│   ├── application.yml                # DataSource · ddl-auto=validate · Flyway · subway.transfer.*
│   ├── application-local.yml          # SQL 로그
│   └── db/migration/                   # V1 지하철 데이터 ~ V6 GitHub 검수 후보 시드
│
├── src/main/java/com/example/demo/
│   ├── DemoApplication.java
│   ├── AppController.java             # 임시 hello world (`/`, `/ping`) — ApiResponse 규칙 이전 코드
│   │
│   ├── common/                        # 도메인 무관 공통
│   │   ├── response/ApiResponse.java           # { success, data } / { success, error }
│   │   └── exception/
│   │       ├── ErrorCode.java                  # status + 기본 메시지
│   │       ├── BusinessException.java
│   │       └── GlobalExceptionHandler.java     # ResponseEntityExceptionHandler 상속
│   │
│   ├── subway/
│   │   ├── engine/                    # ★ 순수 Java. Spring/JPA/Lombok import 금지
│   │   │   ├── SubwayGraph.java       # 불변 인접리스트, Builder (중복 nodeKey 검사)
│   │   │   ├── StationIndex.java      # 역명 → 노드들. 환승 연결성으로 묶는다 (동명이역)
│   │   │   ├── DijkstraSolver.java    # multi-source. cost / seconds / transfers 분리
│   │   │   ├── CostModel.java         # 환승 비용 = 실제초 × 배수 + 고정분
│   │   │   ├── ShortestPathTable.java # APSP 659×659, 4개 층, 부팅 시 1회 생성
│   │   │   └── MidpointScorer.java    # minimax. 표 기반(운영) + 그래프 기반(실험)
│   │   ├── entity/                    # StationNode · StationEdge (@Setter 없음)
│   │   ├── repository/                # JpaRepository 상속만. 부팅 시 findAll() 1회
│   │   ├── config/SubwayGraphConfig.java   # DB → 그래프 → 인덱스 → APSP 를 @Bean 으로
│   │   ├── controller/SubwayController.java
│   │   └── dto/DistanceResponse.java
│   │
│   └── midpoint/
│       ├── controller/MidpointController.java  # GET /api/midpoints
│       ├── service/MidpointService.java        # 검증 + 예외 변환
│       └── dto/MidpointResponse.java
│
└── src/test/java/com/example/demo/
    ├── DemoApplicationTests.java              # @Disabled — 부팅에 DB 가 필요해졌다 (Q16)
    └── subway/
        └── engine/
            ├── SqlGraphLoader.java            # V1 SQL 을 직접 파싱. 테스트 전용
            ├── ShortestPathTableTest.java     # 빌드 시간 · 층 정합성 · 다익스트라 대조
            ├── SubwayPropertyTest.java        # 전치 일관성 · 삼각부등식 관측 · 비대칭 분포
            ├── SameNameStationTest.java       # 동명이역 회귀 (양평)
            └── MidpointScorerAgreementTest.java   # 표 경로 == 그래프 경로
```

> 베이스 패키지가 아직 `com.example.demo` (Spring Initializr 기본값) 다.
> **레포 생성 시 팀원과 함께 정한다** — org/저장소 이름이 패키지 이름을 거의 결정하므로 그 전에 정할 이유가 없다.
> 마감선은 **"두 번째 사람이 clone 하기 전"**. 패키지 이동은 전 파일을 touch 하므로
> 남의 브랜치가 있는 상태에서 하면 전부 충돌한다. 혼자일 때는 IDE Rename Refactor 로 30초.

### 목표 (M1~M5 완료 시점)

```
├── docker-compose.full.yml            # MySQL + Spring (프론트/배포용)
├── .github/workflows/ci.yml           # PR/push 시 빌드+테스트
│
├── src/main/resources/
│   ├── application.yml                # 공통 (DB URL, JPA validate, Flyway, Kakao, Swagger 경로)
│   ├── application-local.yml          # 로컬: SQL 로그 ON, Swagger ON
│   ├── application-prod.yml           # 운영: Swagger OFF, 로그 INFO
│   └── db/migration/
│       ├── V1__init_subway.sql        # station / edge 테이블 + ETL 데이터
│       ├── V2~V5                      # 모임·장소 스키마 확장
│       └── V6__seed_github_place_submissions.sql # 검수 후보 39곳
│
├── src/main/java/<베이스 패키지>/            # 미정 — 레포 생성 시 팀과 결정
│   ├── MidpointApplication.java
│   │
│   ├── common/                        # 도메인 무관 공통 (계획엔 global/ 이었으나 common/ 으로 만들었다)
│   │   ├── exception/                 # ✅ ErrorCode · BusinessException · GlobalExceptionHandler
│   │   ├── response/ApiResponse.java  # ✅ { success, data } / { success, error }
│   │   ├── config/
│   │   │   ├── SwaggerConfig.java     # OpenAPI 메타정보 (미착수 — 지금은 기본값으로 동작)
│   │   │   └── WebClientConfig.java   # Kakao 호출용 WebClient (M5)
│   │   └── log/RequestLoggingFilter.java
│   │
│   ├── subway/                        # 지하철 데이터 + 그래프 엔진
│   │   ├── domain/                    # Station, Edge (active_from 으로 미개통 구간 처리)
│   │   ├── repository/                # StationRepository, EdgeRepository (부팅 시 전체 로드)
│   │   ├── engine/                    # ★ 순수 Java, Spring/JPA 의존 없음
│   │   │   ├── SubwayGraph.java       # 불변 인접리스트 그래프, Builder
│   │   │   ├── DijkstraSolver.java    # 단일 출발지 최단시간
│   │   │   ├── ShortestPathTable.java # APSP 테이블 (short[][]), O(1) 조회
│   │   │   └── MidpointScorer.java    # minimax 점수, top-K
│   │   ├── SubwayGraphConfig.java     # 부팅 시 DB → SubwayGraph → ShortestPathTable 빈 등록
│   │   ├── StationService.java
│   │   └── StationController.java
│   │
│   ├── midpoint/                      # 중간지점 계산 유즈케이스
│   │   ├── dto/                       # MidpointRequest / MidpointResponse
│   │   ├── MidpointService.java
│   │   └── MidpointController.java
│   │
│   ├── place/                         # 자체 장소 + Kakao 실시간 혼합 장소 추천
│   │   ├── config/                    # StationSearchCenter 빈 등록
│   │   ├── client/                    # KakaoLocalClient (실시간 응답은 비저장)
│   │   ├── classifier/                # 장소 적합도 NORMAL/DEMOTED/EXCLUDED
│   │   ├── entity/                    # V5 적용: CuratedPlace · PlaceSubmission · FacilityReport 등
│   │   ├── search/                    # 검색·지도 카메라용 역 평균 중심점
│   │   └── service/                   # 자체 DB 조회 + Kakao 메모리 병합 (미구현)
│   │
│   └── meeting/                       # 모임 생성·참가자·확정 플로우. 투표는 MVP 제외
│
└── src/test/java/<베이스 패키지>/subway/engine/
    └── ShortestPathTableTest.java     # 엔진 단위테스트, DB 불필요
```

---

## 아키텍처 한 줄 요약

```
[ETL] ─SQL─▶ [MySQL: station, edge] ─부팅 시 1회─▶ [SubwayGraph] ─▶ [ShortestPathTable (APSP)]
                                                                          │
                                        요청 ─▶ MidpointService ─▶ MidpointScorer ─(O(1) 조회)─┘
```

- DB는 데이터 원본일 뿐, 경로 탐색은 전부 메모리 테이블에서. 런타임에 `station_edges` 를 조회하지 않는다.
  현재: 801 노드 / 1,900 간선 → **659 역 × 659 역 APSP**, 도달 불가 0쌍.
- `subway.engine` 은 프레임워크 의존이 없다. 이유는 셋이다 —
  채점 기준을 여러 개 비교하기 위해, 테스트가 DB 를 요구하지 않게 하려고, 그리고 학습 목적.
- 노드 키는 `"{역명}:{노선}"`. 환승은 같은 역의 다른 노선 노드를 잇는 간선(`edge_type = 'TRANSFER'`).
- **채점은 역 단위**지만, "같은 역"은 이름이 아니라 **환승 간선으로 이어졌는지**로 정한다.
  양평(5호선)과 양평(경의·중앙선)은 53km 떨어진 다른 곳이라 갈라진다. → question.md Q18
- **환승 페널티는 표를 짓기 전에 들어간다.** 채점기에서 얹으면 이미 버려진 경로를 되살릴 수 없다. → Q11
- ⚠️ `edge.active_from` 은 **아직 없다.** 현재 GTX-A 서울~수서 미개통 구간은
  간선이 SQL 에 아예 없는 방식으로 처리돼 있다. M2 ERD 에서 정리한다.

---

## API

### 현재 (2026-08-23)

| Method | Path | 설명 |
|---|---|---|
| GET | `/api/midpoints?stations=강남,홍대입구,노원` | **중간지점 추천** (minimax) |
| GET | `/api/subway/distance?from=홍대입구&to=강남` | 두 역 사이 최단경로 |
| GET | `/api/subway/stations?q=강남` | 역명 검색 |
| GET | `/`, `/ping` | 임시 스캐폴드. `ApiResponse` 규칙 이전 코드 — 도메인 정리 시 삭제 |

브라우저 주소창에 **한글을 그대로 쳐도 된다** (브라우저가 UTF-8 로 인코딩한다).
`/swagger-ui.html` 에서 폼으로 실행하는 게 제일 편하다.

**`/api/midpoints` 파라미터**

| 이름 | 기본값 | 설명 |
|---|---|---|
| `stations` | (필수) | 참가자 출발역. 콤마 구분 또는 반복. 최대 8명 (임시 상한) |
| `limit` | 3 | 후보 개수 |
| `minGapSeconds` | 480 | 후보끼리 최소 간격. **§9-4 미확정이라 파라미터로 열어뒀다** |

환승 배수(§9-2)는 파라미터가 아니라 `application.yml` 의 `subway.transfer.*` 다.
값이 바뀌면 **APSP 표를 다시 지어야 해서** 재시작이 필요하다 (→ question.md Q11).

응답에 `worstScore`(정렬 기준, 페널티 포함)와 `worstSeconds`(실제 시간)가 **둘 다** 실린다.
정렬한 값을 숨기면 "1위인데 최악 시간이 2위보다 길다" 같은 설명 불가능한 응답이 된다.

### 목표

| Method | Path | 설명 | 미션 |
|---|---|---|---|
| GET | `/api/stations/{stationName}/places` | 자체 장소 + Kakao 실시간 역 주변 추천 | M5 |
| POST | `/api/rooms` 등 | 방 생성 · 참가자 입력 · 중간역/장소 확정 | room API |

상세 스펙은 Swagger UI 참고. 모든 응답은 `ApiResponse` 포맷.

---

## 규칙

- **비밀값은 환경변수로만.** yml 이나 코드에 직접 쓰지 않는다.
- **스키마 변경은 Flyway 마이그레이션 파일 추가로.** 이미 적용된 파일은 수정 금지.
- **새 에러는 `ErrorCode` 에 먼저 추가** 후 `BusinessException` 으로 던진다.
- **엔진(`subway.engine`)에는 Spring/JPA/Lombok import 금지.**
- **엔티티에 `@Setter` 금지.** 변경은 의도가 드러나는 메서드로.
- **응답은 `ApiResponse<T>`로 통일.** 컨트롤러에서 `ResponseEntity`를 직접 반환하지 않는다.
- **경로 탐색은 메모리에서만.** APSP는 `SubwayGraphConfig`에서 부팅 시 한 번 만들고 요청에서는 조회만 한다.
- **`ddl-auto: validate` 유지.** 엔티티와 스키마를 함께 변경하고 기존 마이그레이션은 수정하지 않는다.
- **유일성은 DB UNIQUE 제약으로 보장.** 사전 조회만 믿지 않고 저장 시 제약 위반을 비즈니스 오류로 번역한다.
- **방 코드처럼 추측 불가해야 하는 값은 `SecureRandom` 사용.**
- **엔진 테스트는 Spring·DB 없이 실행.** 실험 전용 코드·데이터는 로컬에만 두고, 회귀 테스트의 입력 자료는 함께 공유한다.
- **ODsay API 사용 금지** — TOS 위반(데이터 시딩 금지). 경로 데이터는 자체 그래프만.
- 커밋 prefix: `feat:` `fix:` `refactor:` `test:` `docs:` `chore:`

---

## TODO (2026-09-01 기준)

- [x] M0 부팅·DB 연결
- [x] M1 지하철 데이터 적재·APSP 엔진
- [x] M2 1·2차 ERD와 V2~V4 스키마
- [x] 2026-09-01 V5 모델 문서와 SQL·JPA 적용 — 익명 신규 장소 제안·자체 장소·시설 수정·관리자 승인
- [x] M3 속성 테스트·골든 테스트
- [x] V2 meeting/place 스키마와 엔티티
- [x] V3 예상 인원 최소 3명 제약
- [x] V4 모임 예정 일시
- [ ] Room API 7개 구현
  - 생성 · 조회 · 참가자 추가/삭제 · 중간지점 · 재확정 · 일정 수정
- [ ] 위치 입력 보조 API 구현
  - 주소 검색 · 좌표에서 가까운 역 최대 2개
- [x] Kakao 최대 3페이지 수집기·적합도 분류·검색 중심점
- [x] 자체 시드 Kakao ID 연결·거리순·서울시 인허가 파일럿
- [x] `submitter_type=ANONYMOUS/GDG/ADMIN/SYSTEM` + 최소 `source_type`과 저장 경계를 V5 모델에 반영
- [ ] 팀 회의에 V5 적용 결과 공유·사후 검토
- [x] V5 확장 마이그레이션 — 신규 5개 테이블 + `room` 공통 스냅샷, 레거시 유지
- [x] V5 JPA 엔티티 전환
  - [x] `Admin` · `CuratedPlace`와 enum 매핑
  - [x] `CuratedPlaceStation` 복합키·연관관계 매핑
  - [x] `PlaceSubmission` 생성 규칙·승인·반려 상태 전이
  - [x] `FacilityReport` 부분 병합·승인·반려 상태 전이
  - [x] `Room` CURATED·KAKAO_LIVE 공통 스냅샷
- [ ] V5 신규 Repository · 승인 트랜잭션 · API
- [ ] 자체 DB + Kakao 실시간 최대 45개 혼합 DTO·서비스·Controller
- [x] 개발용 CORS — Expo Web localhost·사설망 허용, 운영은 환경변수 미설정 시 차단
- [ ] 실제 프론트 통합 · 운영 프론트 주소 설정 · 발표 데모
- [x] GitHub 수도권 원본 45행 정규화 — 검수 대상 39개·폐업 숨김 6개, 후보 39곳 현재 상호 병합
- [x] GitHub 카페 45곳 영업 상태 조사 — 최근 근거 24개·Kakao 동일 주소 등록 15개·폐업 6개·미확인 0개
- [x] awesome-cafe 서울 후보 16곳 — 서울시 인허가 공공 주소·좌표 보완
- [ ] awesome-cafe 인천·경기 후보 9곳 — 전국 인허가 공개파일로 좌표 보완
- [x] V6 — 정규화한 39개 후보를 `place_submission(PENDING)`으로 적재. 좌표 30/39, 폐업 6개 제외
- [ ] 상위 15개 역부터 신규 장소·시설 검수

다음 순서는 승인 시 노출 상태·좌표 없는 후보 처리 결정 → 신규 Repository·승인 트랜잭션 →
관리자 인증·승인 API → 혼합 장소 추천 → Room API → 프론트 통합이다.
팀의 V5 사후 검토는 코드 진행을 막는 선행 조건은 아니다.
제품 결정은 [`docs/design-discussions.md`](./docs/design-discussions.md), 장소 모델은
[`docs/v5-place-schema-plan.md`](./docs/v5-place-schema-plan.md)를 기준으로 한다.

아직 결정할 항목: 승인 즉시 노출할지, 좌표 없는 제안을 어떻게 처리할지, 관리자 인증·익명 스팸 방어,
장소 추천 페이징, 역당 초기 검수 수, 시설 필터 공개 시점이다. 장소당 가까운 역 최대 3개 연결도 팀 검토 대상이다.

### 이전 미션 체크리스트

아래는 과거 미션의 요약이다. 현재 작업 순서는 위 TODO를 따른다.

- [x] **M0** 부팅 확인 — DB 의존성 · `application.yml` · 앱↔MySQL 커넥션 검증
  - [ ] 보류: 베이스 패키지 이전 — 레포 생성 시 팀원과 함께 결정
- [x] **M1** Flyway V1 적재 · `StationNode`/`StationEdge` 엔티티 · `SubwayGraphConfig` · APSP 빌드
- [x] **M1+** 확인용 API (계획에 없던 것) — `ApiResponse` 공통 레이어 + `/api/midpoints`
- [x] **M2/V5 스키마** `place_submission` · `curated_place` · `facility_report` · `admin` 문서와 확장 마이그레이션 적용 (2026-09-01)
- [x] **M3** 엔진 정확성 검증 — 속성 테스트·기준값 대조 완료, 추가 케이스는 의도적 보류
  - [x] 속성 테스트 (`SubwayPropertyTest`) — 전치 일관성 · 비대칭 46.3% · 동명이역 발견
  - [ ] 보류: 기준값 케이스 추가와 교체는 현재 우선순위 아님
- [ ] **M4** 환승 비용 역별 차등 / 배차 대기시간 반영
- [ ] **M5** V5의 익명 제안 기반 자체 장소 DB + Kakao 실시간 최대 45개 혼합 추천 (`docs/m5-place-data-flow.md`)
- [ ] **M6** 배포 (EC2 / Render) + main push 자동 배포
- [x] **M7 설계** 설문 결과 반영 — 투표 제외·대리입력 유지·room API 명세
- [ ] **room 구현** 생성·조회·참가자 추가/삭제·중간지점·재확정·일정 수정

---

## 외부 데이터 출처

- 지하철 역/구간: 자체 ETL (서울 열린데이터광장 + 레일포털 + GTX-A 수동 수집)
- GTX-A 북부 5역(X101~X106): 공공데이터 미제공 → Kakao Local 좌표, gtx-a.com 시간표
- GTX-A 서울역(X106)~수서(X108) 직결: 2026-08 기준 미개통.
  `active_from` 으로 관리할 계획이었으나 **현재는 간선 자체가 SQL 에 없다** (M2 에서 정리)
- 실시간 장소 후보: Kakao Local API (`/v2/local/search/category.json`) — 응답 영속 저장 금지
- 자체 장소·시설: 직접 확인, 사용자/GDG 제보, 라이선스가 확인된 GitHub 자료, 제한적 후보 수집 후 관리자 승인
- 서울시 휴게·일반음식점 인허가 데이터는 awesome-cafe 서울 후보 16곳의 주소·좌표 보조에만 사용. 누락·영업상태 문제로 카페 발견용 마스터나 시설값 원본으로는 사용하지 않음

> **2026-09-12 익명 별점 목표:** place_rating은 공통 장소 ID+익명 식별값 복합 PK, 재평가 시 점수 수정, 평균/평가 수는 조회 계산. 회원·집계 테이블 없음. docs/anonymous-rating-design-2026-09-12.md 참조. 점수는 정수 1~5·DB CHECK 적용, 평균 소수 첫째 자리 반올림·없으면 null/0 및 평가 없음 표시. Expo 프론트가 안전한 난수 UUID 생성·기기 보관, DB 목표 CHAR(36). 요청 전달 위치는 미정, 실제 DB/JPA는 V11 유지.
