# 전체 기능·데이터 구조 재점검 — 2026-09-23

> **9/24 후속 결정:** 프론트 계약을 유지하는 17→13개 범위만 승인·구현했다. 공공 비교 제거 및 모임/content 계약 변경은 보류했다. 아래 12개 목표는 당시 제안이며 현행 소스는 [V23 변경 기록](schema-simplification-v23-2026-09-24.md)을 따른다.

## 결론과 이번 작업 범위

**추천 목표는 소스 V22의 17개 업무 테이블을 12개로 줄이는 것이다.** 미사용 캐시 2개·기존 시설 제보 1개·사전 계산 역 연결 1개·제보 공공데이터 비교 1개가 대상이다. 마지막 둘은 현재 호출되는 기능이므로 대체 처리와 API 수정이 함께 필요하다. 숫자는 Flyway 이력 테이블을 제외한다.

이번에는 전체 HTTP 경로, 내부 예약 작업, DB 읽기·쓰기, 엔티티, 원본/파생 데이터, 외부 호출, 배포 경계를 검토했다. **새 제거 마이그레이션이나 업무 코드 변경은 하지 않았다.** 이전 V22 알림 통합 작업은 그대로 보존했다. 아래 제안은 구현·배포 완료 표시가 아니다.

앞선 판단을 정정한다. `curated_place_station`은 반드시 보관해야 하는 관계 원본이 아니라 좌표로 재생성 가능한 계산 결과다. `place_submission_lookup`도 상태·속성이 있다는 이유만으로 유지할 테이블이 아니다. 기능의 실효성과 MVP 채택 여부를 먼저 판단해야 한다. 다만 과거 일부 MATCHED 성공 기록과 현재 코드 존재를 무시해 ‘기술적으로 한 번도 성공한 적 없다’고 쓰지는 않는다.

## 실제 확인 범위

| 출처 | 확인 결과 | 의미 |
|---|---|---|
| 현재 소스 | V1~V22, 17개 테이블 | V22는 receipt 통합. 기존 V1~V21 파일은 유지 |
| 실행 중 로컬 개발 DB | `midpoint-mysql`, 호스트 3307, Flyway 최신 성공 V15 | 이번에 직접 읽은 데이터. 알림·별점 테이블은 아직 없음 |
| AWS | 과거 사용자 출력 V21 성공 | 이번에 접속하지 않음. 사용자 설명상 개발 테스트 서버지만 로컬의 현재 빈 테이블 판정을 AWS 전체에 그대로 적용하지 않음 |
| API 사용 실적 | 프론트 저장소·접근 로그는 조사하지 않음 | 백엔드 호출처가 없다는 것과 프론트가 공개 API를 쓰지 않는다는 것은 구분 |

로컬 DB는 READ ONLY 트랜잭션으로 건수·상태·공개 지리 데이터를 조회했다. 사용자명·비밀번호·토큰·사진 본문은 조회하지 않았다. DB에는 쓰지 않았다. 소스와 실행 DB가 다른데도 같다고 전제하고 삭제안을 작성하지 않는다.

### 로컬 데이터

| 테이블 | 행 수 | 보존/정리 판단에 쓰는 관찰 |
|---|---:|---|
| `place` | 0 | 기존 DB 캐시, 현행 서비스 호출 없음 |
| `station_collection` | 0 | 위 캐시 수집 기록. incoming FK는 place 하나 |
| `facility_report` | 0 | 기존 시설 제보. 엔티티·테스트만 남고 접수/검수 서비스 없음 |
| `place_submission_lookup` | 0 | 비교 코드가 남아 있어도 이 로컬 DB에 저장된 성공/실패 결과는 없음 |
| `curated_place` | 39 | 전부 ACTIVE, 좌표 있는 장소 37개 |
| `curated_place_station` | 86 | 아래 좌표 재계산과 일치 |
| `place_identity` | 39 | 전부 자체 장소와 연결. 이 DB는 V15라 외부 별점 대상 부재가 분리 불필요의 증거는 아님 |
| `place_submission` | 39 | 전부 SYSTEM/APPROVED. 이름·주소·근거·메모·검토자 각39건, 제출 좌표30건, 관찰시각1건 |
| `place_submission_photo` | 0 | **비어 있어도 현행 사진 기능에 필요하므로 유지** |
| `room` / `participant` | 1 / 0 | 모임은 OPEN, 확정 데이터 없음, 예정일 있음. 만료시각 경과지만 만료 정책은 별도 |
| `admin` | 2 | 활성 SUPER_ADMIN 1, 비활성 REVIEWER 1. 계정 값은 보고서에 싣지 않음 |
| `station_nodes` / `station_edges` | 801 / 1,900 | 지하철 원천. 전체 노드 is_supported=true |

### 800m 재계산 대조

소스의 환승 연결 기준 역 묶음, 소수7자리 평균 중심 좌표, 지구 반지름6,371km Haversine 거리 올림을 별도 읽기 전용 계산으로 재현했다. 역 대표 이름659개·좌표 있는 자체 장소37개에서 계산한 800m 연결은86건이다. 저장된86건과 비교해 **누락0·추가0·거리 불일치0**이었다.

이는 현 로컬 데이터에서 관계를 재구성할 수 있다는 증거다. 변경 후 Java API 회귀 테스트나 부하 측정까지 완료했다는 뜻은 아니다. 후보 하나를 가장 가까운 역에만 붙이는 변경은 하지 않는다. 같은 장소가 여러 역의800m 안에 들 수 있고, 요청 역에서800m 내 모든 장소를 찾는 정책을 유지한다.

## 전체 17개 테이블 판정

| 테이블 | 판정 | 이유·변경 조건 |
|---|---|---|
| `station_nodes` | 유지 | 역·노선별 노드와 좌표 원본. 단순 역명으로 합치면 환승/동명이역 표현 손실 |
| `station_edges` | 유지 | 방향별 소요시간·환승 원본. 노드 속성이나 JSON에 넣으면 간선 FK·개별 검증이 복잡해짐 |
| `room` | 유지, 컬럼 축소 | 대리 입력도 모임 생성·저장 참가자 추천을 사용. 초대 화면 제외가 테이블 제거를 뜻하지 않음 |
| `participant` | 유지 | 모임당3~8명, ID별 입력·삭제·중복 닉네임 허용. room에 합치면 반복 컬럼/배열과 동시 수정 문제 발생 |
| `place_identity` | 우선 유지 | 외부 전용 별점과 카카오 ID 없는 자체 장소를 모두 식별. 통합안은 아래 비교 |
| `curated_place` | 유지, 중복 컬럼 제거 | 승인된 장소의 현재 정보. 제보 원본과 의미가 다름 |
| `place_submission` | 유지 | 여러 번의 부분 제보·승인·반려·근거·사진 소속을 보존. 로컬 기존 원본39건 보호 |
| `place_submission_photo` | 유지 | 제보당0~5장 및 승인 후 누적 공개. 목록에서 BLOB을 읽지 않는 경계도 필요 |
| `place_rating` | 유지 | 장소+익명 UUID당 한 점수. 장소행에 평균만 남기면 내 점수 조회·재평가·인원 집계를 잃음 |
| `admin` | 유지 | 개인별 계정·비활성·검토자 기록 필요. 6명이 하나의 계정을 쓰는 식의 통합은 하지 않음 |
| `submission_notification_job` | 유지 | 일별 작업·재시도·실행권. 여러 제보가 같은 작업을 참조 |
| `submission_notification_activation` | 우선 유지 | 첫 작업 전에도 최초 활성화 경계 보존. job 행에 반복하거나 가짜 job에 넣는 안보다 명확 |
| `place` | 제거 추천 | 현행 DB 캐시 사용처 없음, 로컬0건 |
| `station_collection` | place와 함께 제거 추천 | 현행 수집 기록 사용처 없음, 로컬0건 |
| `facility_report` | 제거 추천 | 신규/수정 제보를 place_submission에서 처리. 로컬0건. 다른 배포 DB에 행이 있으면 변환 설계 먼저 |
| `curated_place_station` | 요청 시 계산으로 대체 후 제거 추천 | 파생86건 재현 확인. 승인·좌표 수정·재구축 관리 제거 가능 |
| `place_submission_lookup` | MVP 비교 기능 종료와 함께 제거 추천 | 관리자 직접 보완 승인으로 대체. 접수·관리자 조회·승인에 남은 의존성부터 제거 |

## 기능별 점검과 변경 영향

### 1. 모임 생성·초대·대리 입력·참가자·추천

`RoomController`, `RoomBatchController`, `ParticipantController`, `RoomMidpointController` → 각 서비스 → room/participant. `RoomMidpointService`는 `RoomService.find`의 참가자 목록을 `MidpointService`에 전달한다. 추천 결과 자체를 DB에 저장하지 않는 현재 방식은 유지한다.

- **제거 후보: room 확정 속성10개** — `confirmed_station`, `confirmed_place_source`, `confirmed_place_source_id`, `confirmed_place_kakao_id`, `confirmed_place_name`, `confirmed_place_url`, `confirmed_place_address`, `confirmed_place_latitude`, `confirmed_place_longitude`, `confirmed_at`.
- **같이 정리할 후보: `host_token`, `status`**. 생성 때 토큰·OPEN을 만들지만 실제 확정 HTTP 경로는 없다. `Room.confirm*`, `matchesHostToken`, `changeScheduledAt`에 업무 호출처가 없다. 생성 응답에는 hostToken/status, 조회에는 status/confirmed가 남아 있다. 참가자 추가에는 OPEN 검사도 남아 있으므로 필드만 DROP하면 안 된다.
- 추천: 위12개 컬럼과 확정 전용 enum/메서드/테스트를 함께 제거하되, 프론트 계약에서 hostToken/status/confirmed 사용 여부를 먼저 정리한다. 공개 계약 폐기를 ‘내부 코드 미사용’으로 판단하지 않는다.
- `code`는 현재 조회·참가자·추천의 주소이므로 유지. `expected_participant_count`는 계획 인원, 실제 참가자 수는 현재 행 개수라 같은 값으로 합치지 않는다. `scheduled_at`은 표시용이지만 실제 입력/응답이며 로컬에도 값이 있다.
- `expires_at` 및 보관 정책은 보류. 기본 OFF라도 삭제 정책을 설계한 코드이고 저장기간 설정은 생성에 사용한다. 정책을 포기할지 정하지 않고 삭제하거나 만료 모임을 정리하지 않는다.
- 단건/일괄 생성의 트랜잭션 차이, 최대8명 잠금, 닉네임 중복 허용은 유지한다. 두 입력 API를 합쳐야 테이블이 줄어드는 것은 아니다.

근거: [Room](../src/main/java/com/example/demo/meeting/entity/Room.java), [RoomService](../src/main/java/com/example/demo/meeting/service/RoomService.java), [일괄 생성](../src/main/java/com/example/demo/meeting/service/RoomBatchService.java), [참가자](../src/main/java/com/example/demo/meeting/service/ParticipantService.java), [추천 연결](../src/main/java/com/example/demo/meeting/service/RoomMidpointService.java).

### 2. 역 검색·지하철 시간·중간지점 계산

`SubwayController`의 역 목록/거리, `MidpointController`의 확인용 추천, 모임 추천은 메모리 그래프/APSP를 공유한다. DB는 부팅 시 원천 조회다. 노드/간선 DB를 합치거나 요청 중 경로 SQL을 도입하지 않는다.

- `StationSearchCenter`는 역 중심을 이미 메모리에서 계산한다. 별도 station 테이블을 추가하지 않는다.
- 노드 원천이 그래프 구성과 지도 중심 구성 때 각각 조회되는 점은 작은 중복이다. 필요하면 부팅 원천 스냅샷을 공유할 수 있지만 수백 행의 부팅2회 조회 때문에 새 테이블/캐시 계층을 도입할 필요는 없다.
- `is_supported`, station/timetable 코드가 현재 계산에서 직접 사용되지 않아도 ETL 원천 정보다. 앱 호출 검색만으로 원천 스키마를 삭제하지 않는다. 현재 모든 노드가 supported라는 사실도 미래 데이터 계약 폐기의 근거가 아니다.
- 확인용 `/api/midpoints`, `/api/subway/distance`는 진단·검증 목적을 갖는다. 공개 노출 범위는 별도 검토할 수 있지만 도메인 테이블 중복이 아니다.

근거: [부팅 구성](../src/main/java/com/example/demo/subway/config/SubwayGraphConfig.java), [역 식별](../src/main/java/com/example/demo/subway/engine/StationIndex.java), [중간지점](../src/main/java/com/example/demo/midpoint/service/MidpointService.java), [검색 중심점](../src/main/java/com/example/demo/place/search/StationSearchCenter.java).

### 3. 주변 장소·800m·카카오 캐시·시설 정렬

현행은 연결 테이블 조회 → 카카오 반경 검색 → ID 중복 제거 → 시설/거리 정렬이다. 추천 변경안은 공개·좌표 있는 자체 장소 조회 → 요청 역 중심과 거리 계산 →800m 필터 → 같은 병합/정렬이다.

- 연결 테이블·복합키 엔티티·리포지토리와 `connectNew`, `reconnect`, `rebuildAll`, 시작 옵션 `rebuild-station-links`를 함께 제거한다.
- `CuratedPlaceStation` 엔티티 대신 장소+계산거리 조회 결과를 사용한다. 좌표 없음 제외, 거리 올림, 경계800m, 다중 역 후보, ACTIVE 검사, 공통 placeId와 기존 sourceId를 보존한다.
- 신규 승인은 거리 연결을 쓰지 않아도 완료되므로 승인 트랜잭션도 짧아진다. 단, 어느 정도 빨라지는지는 측정하지 않았다.
- 현 규모에서는37곳을 계산하면 된다. 크게 증가하면 좌표 범위 사전 필터·공간 조회를 검토한다. 모든 장소를 요청마다 무제한 조회하는 구조가 규모와 무관하게 좋다는 뜻은 아니다.
- 카카오1분 캐시는 외부 호출 절감 목적이므로 유지. 예전 place/station_collection DB 캐시를 제거하는 것과 다르다. 자체 승인 상태·별점을 외부 응답 캐시에 섞지 않는다.
- 시설5개는 고정된 MVP 필터이므로 현재 컬럼 방식 유지. 별도 시설 종류/값 테이블이나 JSON으로 옮기는 것을 추천하지 않는다.
- `KakaoPlaceCollector.collect(SearchRectangle)`와 `KakaoLocalClient.searchCafes` 사각형 경로는 현행 제품 서비스 호출이 없고 테스트만 연결된다. 반경 검색 테스트로 검증 의미를 보존한 뒤 제거 후보. 키워드 검색은 제보 장소 선택에 사용하므로 유지한다.

근거: [장소 조회·병합](../src/main/java/com/example/demo/place/service/PlaceService.java), [후속 요청 시 계산 구현](../src/main/java/com/example/demo/place/service/CuratedPlaceNearbyService.java), [장소 설정](../src/main/java/com/example/demo/place/config/PlaceConfig.java), [캐시](../src/main/java/com/example/demo/place/collector/KakaoPlaceCollector.java).

### 4. 장소 선택·공공데이터 비교·제보 접수

제보 키워드 검색은 카카오 장소 선택 기능이므로 비교 기능과 구분한다. 현재 `PlaceSubmissionService`는 제보/사진과 lookup WAITING 행을 함께 커밋한 뒤, 요청 안에서 `lookupService.process`를 실행한다. 비교 입력/지역이 없으면 NEEDS_REVIEW다.

비교 기능 종료 시 제거 범위:

1. lookup 행 생성과 접수 후 비교 호출.
2. `PlaceSubmissionLookupService`, lookup 엔티티/상태/리포지토리, 순수 matcher, 공공데이터 클라이언트의 제품 호출 경로와 SBIZ 설정.
3. 제출 요청의 `comparison` 필드: 프론트 전환 중 무시하는 호환 단계 또는 동시 계약 변경 중 하나 선택. 공공데이터 실패를 카카오 이름·좌표 자동 저장으로 대체하지 않는다.
4. 관리자 조회의 비교 결과·후보 지도 좌표·이름/주소 fallback, 신규 승인의 MATCHED 경로. 아래 승인 항목과 함께 변경.
5. 현재 기능처럼 보이는 API/ERD/아키텍처 문구. V8 초기 좌표 보완의 기존 SQL·출처 이력은 보존한다. 일회성 수집 스크립트는 제품에서 분리된 이력으로 두거나 아카이브한다.

lookup 행이0이어도 **현재 제보 API가 그것을 INSERT하므로 SQL DROP만 하면 접수가 실패한다.** 반대로 사진도0이지만 현재 요구사항이므로 유지한다. 빈 테이블 수만 보고 정리하지 않는다.

근거: [접수](../src/main/java/com/example/demo/place/service/PlaceSubmissionService.java), [비교](../src/main/java/com/example/demo/place/service/PlaceSubmissionLookupService.java), [키워드 선택](../src/main/java/com/example/demo/place/service/PlaceSubmissionSearchService.java), [과거 비교 검증](place-submission-lookup-plan.md).

### 5. 관리자 목록·상세·승인·반려

신규 장소는 관리자 기본정보 보완이 있거나 MATCHED가 있어야 승인된다. 기존 ACTIVE 장소의 시설 수정은 기본정보 본문 없이 가능하다. 비교를 제거하면 **신규는 관리자 이름·주소·좌표·확인 근거 필수**, 기존 수정은 선택 보완이라는 규칙으로 정리하는 것을 추천한다.

- 신규 제보는 원래 이름/주소/좌표를 저장하지 않아 lookup을 제거하면 관리자에게 비교 기반 이름·지도도 제공하지 못한다. 카카오 ID/링크, 입력된 시설·사진·설명과 직접 확인 UI를 기준으로 계약을 바꿔야 한다.
- 기존 장소의 PENDING 수정 제보는 `resolved_curated_place_id`가 승인 전 NULL이다. 현재 조회는 이 필드와 lookup을 읽으므로 기존 장소 지도/정보까지 자동으로 해결되지 않는다. 기존 공통 ID 연결 또는 제출 카카오 ID로 현재 장소를 조회하는 경로가 필요하다. **공통 placeId 직접 제보를 함께 정리하는 것이 장기 추천**이며 대상 ID와 승인 결과 ID의 의미를 구분한다.
- 장소 현재값과 제보 원본은 합치지 않는다. 로컬에도 기존 제출 좌표30건·현재 좌표37건처럼 원본과 보완 결과가 다르다. 동일 시설명이라도 제보 NULL은 미입력, 현재 UNKNOWN은 모름이라 의미가 다르다.
- `AdminPlaceApprovalService`와 `AdminPlaceReviewService`는 같은 심사 유스케이스다. 작은 `AdminSubmissionReviewService`로 합쳐 관리자 검사·제보 잠금·중복 처리·응답을 공유하는 것은 추천 가능. 읽기 서비스는 별도 유지하고, 같은 트랜잭션/잠금 순서를 보존한다.
- 반려사유·검토자·시각·상태, 원출처·관찰일은 기록이 있으므로 삭제하지 않는다. 공개 API가 안 받는 필드라는 이유로 초기 SYSTEM 제보39건의 이력을 없애지 않는다.

근거: [승인](../src/main/java/com/example/demo/admin/service/AdminPlaceApprovalService.java), [반려](../src/main/java/com/example/demo/admin/service/AdminPlaceReviewService.java), [관리자 조회](../src/main/java/com/example/demo/admin/service/AdminPlaceSubmissionQueryService.java).

### 6. 공통 장소 식별·중복 카카오 ID

`curated_place.kakao_place_id`는 V13 이전을 위해 남긴 중복 컬럼이다. 현재 JPA `getKakaoPlaceId()`는 place_identity의 값을 읽으며 신규 승인은 공통 ID에 쓴다. **두 곳을 동기화하려고 코드를 더 넣기보다 구컬럼과 UNIQUE를 제거하는 것을 추천**한다. 이전 전에 NULL 차이를 포함해 대조하고, 구컬럼에만 있는 값을 보존한 다음 진행한다. 로컬39곳은 양쪽 모두 NULL이어서 충돌0건이나 AWS의 신규 승인 행까지 검증한 것은 아니다.

공통 식별/자체 장소 구조의 현실적인 선택지는 다음과 같다.

| 안 | 얻는 것 | 대가·추천 |
|---|---|---|
| 현행 분리 + 중복 카카오 컬럼 제거 | 제약·외부 별점·공통 ID 안정성 유지 | **이번 MVP 추천.** 응답/다수 FK 재작성 없이 명확한 중복만 제거 |
| 분리 유지 + curated_place의 PK를 공통 ID와 공유 | 자체 PK/공통 ID 두 숫자 혼란 감소 | 테이블 수는 같고 승인 결과·legacy FK·sourceId 이관 필요. 초기 숫자가 같다는 전제로 하면 안 됨 |
| 한 장소 테이블로 통합 | 테이블1개·일부 JOIN 감소 | 외부 전용 행은 이름/좌표/시설/출처 등이 없는 상태여야 함. 기존 NOT NULL/CHECK를 조건부로 바꾸고 내부 장소 ID 참조를 모두 이전해야 함. **가능하지만 지금 최우선은 아님** |

외부 전용 장소 때문에 분리가 유일하게 가능한 설계라고 말하지 않는다. 통합할 수 있지만 공통 ID 보존·필수 정보 제약·조회 공개 조건까지 다시 설계하는 비용이 있다. 현재 작은 DB에서 테이블1개 감소보다 미사용5개와 명백한 중복부터 제거하는 편이 낫다.

근거: [V13](../src/main/resources/db/migration/V13__add_place_identity.sql), [자체 장소 엔티티](../src/main/java/com/example/demo/place/entity/CuratedPlace.java), [공통 ID 조회·발급](../src/main/java/com/example/demo/place/repository/RatingPlaceRepository.java).

### 7. 상세·사진/설명·도보·별점

- `/api/places/detail`은 기본정보·시설·사진·설명·별점을 제공한다. `/api/places/{placeId}/content`는 설명·사진 ID 일부를 다시 제공한다. **공개 상세 하나로 계약 통합 후 content API 폐기 후보**다. 프론트 사용 확인과 응답 차이(사진 객체/ID 배열, 자체 대상/외부 대상)를 검토한다. JPEG 본문 및 관리자 사진 경로는 별도 유지한다.
- `PlaceWalkingService`는 목적지 좌표를 얻기 위해 상세 전체를 호출해 사진 목록과 별점 집계까지 읽는다. **공개 상태·좌표 조회를 공유하는 작은 경로로 분리해 상세와 도보가 재사용**하도록 개선 후보. API를 더 늘리거나 도보 테이블을 만들 필요는 없다.
- 별점·상세의 placeId/kakaoPlaceId 검증, 공개 상태 검사에 중복이 있다. `RatingPlaceRepository`는 이미 일반 공통 식별 조회로 쓰이므로 역할에 맞게 이름·책임을 정리할 수 있다. 단순 조회와 별점 쓰기의 재검사·잠금은 제거하지 않는다.
- 별점 평균/수는 조회 시 집계하는 현재 방식 유지. 별도 통계 테이블이나 평균 컬럼을 추가하지 않는다. 익명 UUID는 로그인/방문 인증이 아니다.
- 사진 테이블은 제보에 소속된 원본이며 장소별 공개 사진은 승인 상태로 계산한다. 승인마다 BLOB을 장소 테이블로 복사하지 않는다. 대표 사진·누적 순서도 현재 조회 규칙으로 표현 가능하다.

근거: [상세](../src/main/java/com/example/demo/place/service/PlaceDetailService.java), [도보](../src/main/java/com/example/demo/place/service/PlaceWalkingService.java), [content·사진 경로](../src/main/java/com/example/demo/place/controller/SubmissionPhotoController.java), [사진 저장/공개](../src/main/java/com/example/demo/place/service/SubmissionPhotoStore.java), [별점](../src/main/java/com/example/demo/place/service/PlaceRatingService.java).

### 8. 관리자 인증·인가·로그인 제한

계정별 인증·세션·CSRF·BCrypt·활성 여부·로그인 실패 제한은 그대로 필요하다. 회원 테이블·세션 DB를 새로 도입하지 않는 현재 단일 서버 구성이 이미 작다.

- 현행 검수 API에서는 세 역할이 같은 권한이다. 차이는 미구현 operations/accounts 경로를 위한 예약 정책에 주로 존재한다. `facility-reports` 예약 경로는 레거시 정리와 함께 제거 추천. 미구현 경로까지 실제 기능처럼 문서화하지 않는다.
- role 컬럼 제거는 우선순위가 낮다. `/auth/me` 응답과 기존 계정 데이터에 있어 API 변경을 수반하고 줄어드는 것은 컬럼1개다. 계정 관리·운영 권한을 MVP에서 버리기로 확정하면 후속 단일 권한으로 단순화 가능하다.
- Security 필터와 서비스에서 현재 계정 상태를 반복 조회한다. 검수 서비스가 직접 호출될 때의 권한 경계까지 고려해 공통 권한 확인으로 묶을 수 있으나 성능 추측만으로 검사 자체를 없애지 않는다.
- 로그인 검증 전역 synchronized는 현재 소수 관리자에서 사용한다. 별도 Redis/잠금 테이블을 도입할 이유로 취급하지 않는다. Nginx IP 제한과 계정별 제한은 서로 다른 대상이라 하나로 합칠 중복 기능도 아니다.

근거: [보안 필터](../src/main/java/com/example/demo/admin/config/AdminSecurityConfig.java), [경로 정책](../src/main/java/com/example/demo/admin/config/AdminAccessPolicy.java), [실패 제한](../src/main/java/com/example/demo/admin/config/AdminLoginAttempts.java).

### 9. 정기 Slack·RabbitMQ·ERROR 알림

V22에서 제보별 완료 표시는 이미 제보 FK로 통합했다. job까지 제보에 넣으면 일별0건 작업·재시도·실행권이 제보 수만큼 반복된다. 활성화는 작업이 생기기 전부터 필요한 경계라 우선 유지한다.

**기능 필요성만 보면 하루1회 Slack 알림에 RabbitMQ가 필수는 아니다.** 스케줄러→DB 작업 실행→Slack→DB 결과로 줄일 수 있고 publisher/consumer/confirm/재발행/DLQ 및 브로커 운영이 줄어든다. 대신 메시지 전달·DLQ 학습 목표를 포기하며, 재시작 복구·실행권·실패 기록은 직접 실행 경로에도 필요하다. 단순화와 누락 방지를 함께 검증해야 한다.

현재 프로젝트는 큐 학습을 위해 선택한 기록이 있으므로 **이번 DB 정리에서는 큐를 유지하고, 학습 목표 변경 시 별도 결정**하는 것을 추천한다. 유지 결정을 ‘제품에 필수’라는 설명으로 포장하지 않는다.

- `createAndPublish`는 현재 스케줄러가 사용하는 경로가 아니며 테스트만 호출한다. 정상 스케줄러는 `ensureSaved` + 발행 예약을 사용한다. 초기 직접 발행 경로를 정리하고 핵심 저장/충돌/커밋 테스트를 현행 경로로 옮길 수 있다.
- `findByStatusInAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc`는 현행 main 호출이 없다. 활성 쿼리는 `findRepublishCandidates`다.
- 과거 시간범위 count 메서드는 누락 재현 통합 테스트에서만 사용한다. 회귀 의미는 남기고 테스트 SQL로 이동하면 제품 리포지토리의 혼란을 줄일 수 있다.
- 정기 알림과 ERROR 알림은 실패 경계가 다르다. ERROR를 같은 DB/큐에 얹으면 그 장애 때 로그 알림도 영향을 받으므로 하나의 업무 파이프라인으로 합치지 않는다. 공유 가능한 HTTP 기본 처리만 별도 검토한다.

근거: [스케줄](../src/main/java/com/example/demo/notification/NotificationSchedule.java), [처리기](../src/main/java/com/example/demo/notification/NotificationJobHandler.java), [발행 저장](../src/main/java/com/example/demo/notification/NotificationJobDispatchService.java), [알림 계약·선택 이유](notification-current-contract.md).

### 10. 레거시 코드·배포·문서

- place/station_collection 제거 시 `Place`, `StationCollection`, 두 Repository, `FeatureSource` 등 그 경로에서만 쓰는 타입을 같이 정리한다. facility_report는 엔티티·전용 테스트·예약 권한도 포함한다.
- `RoomRepository.existsByCode`, `CuratedPlaceRepository.existsByKakaoPlaceId`는 업무 호출이 없다. 존재 여부 선확인용 코드가 있다고 실제 저장 정책으로 오해하지 않게 제거 후보. 제보 서비스에 주입만 되고 사용되지 않는 `CuratedPlaceRepository`도 비교 정리 때 제거한다.
- CI·수동 배포·Flyway/JPA validate·환경변수 비밀 설정은 유지한다. 검증 없는 자동 DDL로 바꾸는 것은 단순화 목표가 아니다.
- 현재 문서에 과거 범위/현재 범위를 함께 싣고 이전 도식들을 계속 유지해서 독자가 기능 존재를 과대해석하기 쉽다. 현행 시스템 요약·API 계약·물리 DBML·단일 논리 Chen을 기준으로 두고, 과거 결과는 이력 링크로 옮긴다. 목표 모델을 현재 적용 모델로 덮어쓰지 않는다.
- 새 Chen을 다시 그리기 전에 아래 실행안을 결정한다. 물리17개를 무조건 같은 비중으로 배치하는 것이 요구사항 검토를 돕지 않는다.

## 권장 실행 순서와 완료 조건

| 단계 | 변경 | 적용 전/후 확인 |
|---|---|---|
| 1 | 미사용 place·station_collection·facility_report 제거 | 대상 DB 빈 행 확인. 비어 있지 않으면 마이그레이션을 중단하고 보존/이전. 관련 코드 제거 후 JPA validate·전체 일반 테스트 |
| 2 | 800m 사전 연결을 요청 계산으로 변경 후 테이블 제거 | 기존86건 대조 + 800m/800.1m·좌표없음·숨김·동일장소 다중역·승인 후 즉시조회·공통ID 회귀 |
| 3 | 공공 비교 제거와 관리자 직접 확인 흐름 확정 | 신규 승인 필수값·기존 수정·PENDING 대상 장소 표시·comparison 요청/응답 전환·사진 접수/원자성 검증 |
| 4 | 확정10개·host_token/status·중복 카카오 컬럼 정리 | 구값 보존 필요와 프론트 계약 점검, 코드/응답/잠금조건/enum 정리. 고유 ID 숫자 일치 가정 금지 |
| 5 | content/detail 통합·도보 좌표 조회 경량화·미사용 메서드 제거 | 프론트 참조, 공개/관리자 사진 경계, 숨김 장소·외부 대상·별점 잠금 보존 |
| 별도 | 공통 장소 통합·큐 제거·role 제거·만료 정책 | 기능/학습 목표 변경이 필요하므로 위 정리와 섞지 않음 |

후보5개를 위 순서로 정리하면 **17→12개**. 이 중 역 연결과 공공 비교는 현재 호출되므로 대체/종료 구현이 먼저다. room 등 컬럼 정리는 이 숫자와 별개다. 공통 장소까지 통합하면11개도 가능하지만 이번 추천은12개다. `DROP`만 모아 실행하거나 빈 로컬을 서버에 덮어써 수를 맞추지 않는다. 적용된 마이그레이션은 수정하지 않으며 새 버전으로 순서대로 전환한다. 기존 배포의 앱 중지·백업·마이그레이션·새 앱 확인 순서를 유지한다.

## 검증과 한계

이번 감사의 증거는 소스 호출처·스키마 대조, 로컬 읽기 전용 집계, 별도800m 재계산이다. 코드 수정이 없는 감사라 테스트를 새로 실행하지 않았다. 이전 V22의91개 통과 결과는 이번 제안들이 구현·검증됐다는 뜻이 아니다. 외부 API·Slack·AWS·프론트 사용실적은 이번에 검증하지 않았다.

기억할 개념: **파생 데이터**는 좌표처럼 원본에서 재계산할 수 있는 값이다. **생명주기**가 다른 제보 원본/승인 현재값은 같은 컬럼 이름이어도 별개 정보다. **계약 변경**은 내부 미사용 코드 삭제와 달리 프론트가 받는 필드·동작까지 맞춰야 한다.

글감: **테이블17개를12개로 줄이기 전에 확인한 것들** — 빈 테이블, 실제 호출, 원본/파생을 나눠 판단하고86건 재계산 일치로 설계 변경의 근거를 남긴 사례.
