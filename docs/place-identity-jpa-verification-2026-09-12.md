# 공통 장소 식별 JPA·조회 전환 검증

역할: 공통 식별자 조회 전환의 변경 범위, 실제 DB 검증 및 원본 적용 전 조건을 기록한다.

## 적용 상태

- 소스 코드와 V13 마이그레이션 준비 완료. 원본 `midpoint` DB는 V12이며 V13은 아직 적용하지 않았다.
- 복원 DB `midpoint_restore_check_20260912`에서 JPA validate와 앱 부팅, 실제 Repository 조회 검증 완료.
- 원본 서버의 기존 빌드와 분리해 `build/identity-verification`에서 컴파일·실행했다. 새 소스로 원본 서버를 재시작하려면 먼저 V13 적용이 필요하다.
- 복원 DB는 SQL 수동 리허설 상태이며 Flyway 이력은 V12다. 이번 실행은 Flyway V13 적용 검증이 아니다.

## 변경

- PlaceIdentity 엔티티를 추가했다. CuratedPlace는 필수 일대일 연결로 참조하고 카카오 ID는 연결된 식별자에서 읽는다.
- 기존 curated_place.kakao_place_id 컬럼과 값은 유지하지만 새 JPA는 해당 컬럼을 매핑하지 않는다. 기존 장소 PK·sourceId·curatedPlaceId 의미는 유지한다.
- 자체 장소 생성 팩토리는 외부 ID가 없는 독립 식별자를 함께 만든다. PERSIST만 전파하며 REMOVE는 전파하지 않는다. 외부 ID 기반 동시 생성·승인 재사용 흐름은 후속이다.
- 검색의 IN 조회와 중복 존재 검사 조건은 placeIdentity.kakaoPlaceId를 사용한다.
- 검색 IN 조회와 역 주변 추천은 식별자까지 JOIN FETCH하여 조회 트랜잭션 종료 후 안전하게 응답을 만든다. 외부 API 대기까지 DB 트랜잭션을 늘리지 않았다.
- 기존 병합 단위 테스트를 실제 CuratedPlace와 PlaceIdentity를 사용하는 형태로 보강했다.

## 실제 DB 비교

외부 서비스의 변동을 제거하기 위해 Kakao 응답은 고정된 가상 시험 데이터로 대체했다. DB 조회·JPA·정렬·병합·검색 서비스는 실제 코드를 실행했다. 외부 API 실호출이나 화면 E2E 검증으로 표현하지 않는다.

- 기존 빌드+원본 V12와 변경 빌드+복원 DB를 각각 실행했다.
- 659개 역의 추천 결과 전체 및 검색 페이지 1~3 응답을 순서대로 해시했다.
- 두 실행 SHA-256 일치: `fb20bdab287784017612a3bb26e70ae4b95853cc1412b407fba9185c03b9f72f`.
- 각 실행에서 자체 장소-역 연결 조회 합계 86건.
- 복원 DB의 공통 식별자에만 임시 카카오 ID를 지정하고 기존 컬럼은 NULL로 유지했다. exists 조회·IN 조회·트랜잭션 밖 ID 읽기·검색 registered/curatedPlaceId·추천 외부 후보 중복 제거 모두 성공했다.
- 위 추천의 SQL 실행은 1회였다. Hibernate 통계의 prepareStatementCount로 확인했다.
- 임시 ID는 finally에서 NULL로 복원했다. 실제 데이터의 기존 카카오 ID가 전부 NULL인 것을 사전 확인한 복원 DB 전용 시험이다.
- 실행 도구는 Git 제외 `outputs/identity-verification/IdentityVerification.java`와 `build.gradle.init`에 보관했다. 비밀값은 환경에서만 주입했으며 결과에 출력하지 않았다.
- 최종 장소·모임 단위/MVC 회귀 테스트 91개 통과, 실패·오류·건너뜀 0개.
- 시험 종료 후 기존 13개 테이블의 양방향 대조에서 차이 0건 재확인. 원본 서버 Swagger HTTP 200 유지 확인.

## 다음 적용 단위

원본의 최신 백업을 다시 생성하고 새 복원 DB에서 정식 V13 Flyway 실행을 확인한 뒤 원본 마이그레이션·서버 재시작을 진행한다. 기존 카카오 ID 컬럼 삭제는 별도 후속이다. 새 API·별점·제보 통합은 이번 변경에 포함하지 않는다.

## 2026-09-12 19:48 원본 V13 적용 완료 — 위 적용 전 상태보다 우선

- 새 DB `midpoint_v13_verify_20260912`에 V12 백업을 복원하고 정식 MigrationMain/Flyway로 V13 적용 성공. 13개 마이그레이션 검증 성공, 누락/카카오 ID 불일치 0건.
- 원본 최신 백업: `outputs/db-backups/v13-apply-20260912/original-v12.sql`. SHA-256 `806b938430ead88902470614fa55f6b0a09c594939394cc4bde7ac9536e1a81c`. 별도 `midpoint_pre_v13_20260912` DB에 복원 완료.
- 원본 `midpoint`에 정식 dbMigrate 실행, V12 → V13 성공. 기존 마이그레이션 파일 및 카카오 ID 컬럼을 수정/삭제하지 않았다.
- 최신 백업 복원본과 원본을 모든 기존 데이터 컬럼으로 양방향 비교: Flyway 이력을 제외한 12개 테이블에서 누락·변경·추가 0건. Flyway 이력은 V13 success=1 확인.
- 자체 장소 39행·공통 식별자 연결 39개·연결 누락/카카오 ID 불일치 0건. 역 연결 86행 유지.
- 실행 중인 이전 서버는 없었으며, 최신 코드로 원본 DB에 연결하는 서버를 시작했다. JPA validate 및 8080 부팅 성공.
- 실제 GET 검색(왕십리 카페, page=1): HTTP 200, 15곳. 실제 GET 왕십리 추천: HTTP 200, 47곳(자체 2곳 + 외부 45곳), 반경 800m. Swagger HTTP 200.
- 외부 실응답은 파일/DB에 저장하지 않고 건수·상태만 기록했다. 이전의 659역 고정 외부 응답 비교와 이번 실제 연동 검증은 별개의 검증이다.
- 이제 공통 식별의 기존 데이터 이전·JPA 조회 전환·원본 적용까지 완료했다. 별점/제보의 새 저장 흐름 및 기존 카카오 ID 컬럼 삭제는 후속이다.
