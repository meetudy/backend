> **2026-09-23 재점검:** 현재 알림 계약은 [현행 문서](notification-current-contract.md)다. AWS 활성화·직접 Webhook 수신 확인과 첫 정기 작업 종단 검증 미완료 상태를 유지한다. 아래 개발 단계의 OFF/미배포는 당시 이력이다. 별점 V21·ERROR 로그 알림은 [전체 현황](current-system-status.md)을 따른다.

# 익명 제보 알림 — 현재 계약과 운영 상태

> **2026-09-21 AWS 테스트 서버 확인:** 사용자 제공 터미널 결과와 수신 확인에 따라 V19·V20 적용, 알림 테이블 쓰기 권한, RabbitMQ 정상 기동, 실제 Slack Webhook 수신, 알림 플래그 4개 true 및 정상 큐 소비자 1개를 확인했다. 코드의 기본값 false와 서버 설정 true는 구분한다. 최초 활성화 시각은 DB에 보존하는 정책이다. 첫 정기 20시 작업의 생성→소비→완료 기록까지의 전체 검증은 아직 남아 있다. 아래 날짜별 미적용·OFF 기록은 당시 이력이다.

## 알림 계약 — 2026-09-21 현행

### 호출 경계

| 구분 | Path / 메서드 | Request | Response / 결과 |
|---|---|---|---|
| 내부 예약 작업 | HTTP 경로·메서드 없음 | 한국 시간 20시 일별 작업. 20:00~20:10에 5초마다 확인 | 작업 저장 후 RabbitMQ에 발행. 0건은 EMPTY, Slack 전송 없음 |
| 내부 RabbitMQ 메시지 | 기본 exchange, routing key `submission.notification`; HTTP 아님 | JSON `{"jobId":123}`. persistent 메시지, durable 큐 | 발행 confirm/return 확인; 소비 처리 정상 반환 후 AUTO ACK |
| 외부 Slack 전송 | `POST https://hooks.slack.com/services/{비공개 경로}` | `Content-Type: application/json`, `text` 문자열 | HTTP 200 및 공백 제거 본문 `ok`일 때만 성공. ApiResponse로 감싸지 않음 |

기존 `POST /api/place-submissions`는 제보 접수 API다. 제보 요청마다 큐에 발행하거나 Slack을 호출하지 않는다. 알림 활성화·재발행·Slack 전송용 공개 API는 없다. 채널 방문 알림이나 Slack 안에서 승인·반려하는 기능도 없다.

### Slack 요청 예시

```json
{"text":"[Meetudy 제보 알림]\n2026-09-21 20:00 기준 (한국 시간)\n검토가 필요한 미통지 제보가 3건 있습니다.\n관리자 화면에서 확인해 주세요."}
```

현재 메시지에는 건수와 기준 시각만 있으며 관리자 페이지 URL·버튼은 구현하지 않았다. 실제 Webhook URL은 `SLACK_WEBHOOK_URL` 비밀 설정으로만 관리한다. 프론트·노션·로그·저장소에 값을 기록하지 않는다. 연결 제한 3초, 연결부터 응답 본문까지 전체 10초, HTTP 내부 재시도·리다이렉트 없음. 비정상 HTTP·본문·타임아웃은 전송 실패로 반환하고 DB 재시도 정책이 처리한다.

### 집계·중복·재시도

- 대상: `submitter_type=ANONYMOUS`, `submission_status=PENDING`, `activated_at <= created_at < window_end`, 완료 기록 없음. 재시도 때도 현재 조건으로 다시 조회한다.
- `window_end`는 당일 한국 시간 20시다. `window_start`는 최초 활성화 또는 마지막 SUCCEEDED/EMPTY 경계이며, 실제 제보 조회 하한은 항상 최초 활성화 시각이다. 늦게 커밋된 미통지 제보를 다음 날 포함하기 위해 둘을 구분한다.
- 활성화 행 `id=1`을 명시적으로 한 번 저장하고 재시작·재활성화 시 기존 시각을 보존한다. 당일 20시 이후(정각 포함)에 활성화하면 첫 집계 종료는 다음 날 20시다.
- 작업 저장 커밋 → 발행 예약 커밋 → 큐 발행. `publish_not_before`가 최소 120초 발행 간격을 보장한다. DB와 RabbitMQ를 하나의 원자적 트랜잭션으로 묶지 않으며 미발행·불확실한 발행은 DB에서 복구한다.
- 소비자는 조건부 UPDATE로 실행권을 획득한다. 실행권 60초와 매 실행 UUID 토큰을 사용하고 외부 호출 중 DB 잠금을 유지하지 않는다. 성공 시 작업 완료와 이번 전송에 선택한 제보 ID들의 receipt INSERT를 같은 트랜잭션으로 커밋한다.
- 전송 실패는 기본 120초 후 재시도하며, 다음 시도가 `window_end + 10분`을 넘으면 FAILED로 보존한다. 스케줄러 주기 때문에 정확히 120초에 시작한다고 보장하지 않는다. 기한은 전송 시작을 제한하며 마지막 요청 응답은 이후에 끝날 수 있다.
- 다음 날은 이전 실패 작업을 재사용하지 않고 아직 PENDING인 미통지 제보를 새 작업에 포함한다. 기한이 지난 모든 행을 강제로 FAILED로 정리하는 작업은 없다.
- 이미 완료된 작업·다른 소비자가 실행 중인 작업은 중복 처리하지 않는다. 다만 Slack 성공 뒤 응답 유실/DB 저장 실패는 재전송될 수 있다. DB 토큰은 늦은 DB 갱신을 막지만 이미 나간 HTTP 게시를 취소하지 못한다. 정확히 한 번 게시를 보장하지 않으며 누락보다 드문 중복을 선택했다.
- 잘못된 메시지·없는 작업·DB 처리 예외는 재큐잉 없이 거절하여 `submission.notification.dlq`에 격리한다. DLQ는 자동 소비·복귀·TTL이 없다. 유효한 DB 미완료 작업의 복구는 스케줄러가 담당한다. Slack 전송 실패를 DB에 정상 기록한 경우는 ACK한다. 종료 중 미완료 전달은 재전달할 수 있다.
- 소비자 1개, prefetch 1, durable 정상 큐/격리 큐. 현재 classic 큐의 dead-letter 전달 자체는 무손실 감사 저장소를 보장하지 않는다.

### 정상 처리 시퀀스

```mermaid
sequenceDiagram
    participant S as Spring 스케줄러
    participant D as MySQL
    participant Q as RabbitMQ
    participant C as 같은 앱의 소비자
    participant W as Slack Webhook
    S->>D: 일별 작업 저장 및 커밋
    S->>D: 발행 예약(120초) 및 커밋
    S->>Q: jobId 발행 / confirm 확인
    Q->>C: 작업 전달
    C->>D: 조건부 실행권 획득(60초·토큰)
    C->>D: 활성화 이후 미통지 PENDING ID 조회
    alt 대상 없음
        C->>D: EMPTY 커밋
    else 대상 있음
        C->>D: 토큰·기한 검사 / 시도 횟수 기록
        C->>W: POST text (전체 10초 제한)
        W-->>C: 200 + ok
        C->>D: SUCCEEDED + 선택 ID 완료 기록 원자적 커밋
    end
    C-->>Q: 정상 반환 후 AUTO ACK
```

### 선택 이유

MySQL+스케줄러만으로도 현재의 하루 한 번 알림은 구현할 수 있었다. 팀은 비동기 처리·큐 사용 경험을 목표에 포함하여 RabbitMQ를 선택했다. MySQL은 업무 상태와 재발행 근거, RabbitMQ는 작업 전달을 맡는다. 큐가 DB 완료 기록을 대체하지 않는다.

시간 범위만 저장하는 안은 늦게 커밋된 제보를 놓칠 수 있어 제보별 완료 기록으로 변경했다. 접수와 집계를 잠금으로 직렬화하는 대안보다 접수 지연을 줄이는 쪽을 선택했다. 오류 메시지는 폐기 또는 무한 재큐잉 대신 별도 DLQ에 보관한다. Slack은 이미 사용하는 팀 채널에 검토 안내를 모으기 위해 선택했다.

## 알림 물리 모델 — V16~V20

```mermaid
erDiagram
    place_submission ||--o| submission_notification_receipt : "알림 완료 기록"
    submission_notification_job ||--o{ submission_notification_receipt : "전송 대상"
    submission_notification_activation {
        tinyint id PK "CHECK id = 1"
        datetime activated_at "DATETIME(6), NOT NULL"
    }
    submission_notification_job {
        bigint id PK "AUTO_INCREMENT"
        datetime window_start "DATETIME(6), NOT NULL"
        datetime window_end UK "DATETIME(6), NOT NULL"
        varchar status "VARCHAR(20), NOT NULL"
        int attempt_count "NOT NULL DEFAULT 0"
        datetime next_attempt_at "DATETIME(6), nullable"
        varchar execution_token "VARCHAR(36), nullable"
        datetime lease_until "DATETIME(6), nullable"
        datetime publish_not_before "DATETIME(6), nullable"
    }
    submission_notification_receipt {
        bigint submission_id PK,FK
        bigint job_id FK "NOT NULL"
    }
```

- `submission_notification_receipt.submission_id` → `place_submission.id`: 제보 1건에 완료 기록 0..1건. 독립 receipt ID·별도 전송 시각 컬럼은 없다.
- `submission_notification_receipt.job_id` → `submission_notification_job.id`: 작업 하나에 완료 기록 0..N건. 두 FK는 삭제 CASCADE가 없으며 참조 중인 부모 삭제를 막는다.
- activation은 독립 singleton이며 job이나 제보를 향한 FK가 없다. job에도 제보 FK는 없고 receipt가 두 테이블을 연결한다.
- 모든 알림 DATETIME은 마이크로초 정밀도와 한국 로컬 시각을 사용한다. V19는 기존 `place_submission.created_at`도 DATETIME(6)으로 바꾼다.
- 작업 UNIQUE: `window_end`. CHECK: `window_start < window_end`, `attempt_count >= 0`, 허용 상태 6개. 인덱스: `(status, next_attempt_at)`.
- PENDING/RETRY_WAIT는 next_attempt_at 필수. PROCESSING/SUCCEEDED/FAILED/EMPTY는 NULL. PROCESSING에서만 execution_token·lease_until이 모두 필수이며 다른 상태에서는 둘 다 NULL이다.
- 상태: PENDING → PROCESSING → SUCCEEDED / EMPTY / RETRY_WAIT / FAILED. RETRY_WAIT 및 만료 PROCESSING은 기한 내 재획득 가능하다. publish_not_before는 실행권과 별개의 발행 간격 제어다.

Chen에서는 완료 기록을 제보에 종속된 확장 정보(1:0..1)로 표현한다. 물리 PK는 제보 PK를 공유하며, 자체 부분키를 가진 약한 엔티티로 표현하지 않는다. 작업과 완료 기록은 1:N 일반 관계다. singleton 활성화는 독립 엔티티다.

## 검증 근거

- 코드: notification 패키지, PlaceSubmissionRepository, V16~V20, application.yml.
- 배포 근거: 2026-09-21 대화에서 사용자가 제공한 AWS 터미널 결과와 Slack 수신 확인. 이번 문서 작업에서 서버에 다시 접속하거나 전송하지 않았다.
- Slack Sender 추가 후 단위 테스트 56개 통과 기록. 이전 단계 DB/큐 통합 15개와 RabbitMQ 8개 통과 기록은 별도 실행이며, 이번 문서 변경에서 재실행한 결과가 아니다.
- 남은 검증: 실제 정기 작업의 job/receipt 결과, 실패 복구·DLQ 적재 운영 관찰. 큐 소비자 연결과 직접 Webhook 수신만으로 전체 흐름 완료를 주장하지 않는다.


<details>
<summary>활성화 이전 준비·검증 이력 (현재 상태 아님)</summary>

# Slack 알림 메시지 전송 틀 설계 중 — 인수인계

> **2026-09-21 Slack 전송기 구현:** Incoming Webhook 실제 Sender를 추가하고 로컬 HTTP 서버 포함 단위 테스트 56개를 통과했다. 실제 URL 조회·Slack 호출·운영 활성화는 미수행. NOTIFICATION_SLACK_ENABLED도 기본 false다. 다음은 AWS 환경변수/DB 권한/큐 전환 준비와 실제 전송 시점 합의. docs/notification-handoff-2026-09-20.md 참조.

> **2026-09-21 오류 격리 완료:** 처리 예외는 정상 큐 이름 + .dlq에 보관하며 자동 복귀하지 않는다. 종료 중 미완료 메시지는 재전달하고 DB 미완료 작업은 기존 스케줄러가 복구한다. 단위 47개 + DB/큐 통합 15개 + RabbitMQ 8개 = 70개 통과. 실제 Slack·운영 활성화·기존 큐 변경은 미수행, 기본 OFF. 다음은 실제 Slack Sender 구현과 운영 큐 전환 준비. docs/notification-handoff-2026-09-20.md 참조.

> **2026-09-21 자동 실행 최신:** 작업 생성·재발행 스케줄러 구현 완료, 기본 OFF. V20 발행 예약 추가. 단위 46개 + 실제 DB/큐 통합 15개 = 61개 통과. V1~V20 전체 Flyway/JPA 검증과 가짜 전송기 검증 완료, 실제 서비스 DB·Slack·운영 활성화는 미수행. 아래 자동 실행 미구현 및 53/44개 기록은 과거 기록이다.

> **2026-09-21 최신 변경:** 사용자가 제보별 알림 기록 추가를 승인했다. V19는 created_at을 DATETIME(6)으로 맞추고 submission_notification_receipt에 전송한 제보 ID와 작업 ID를 기록한다. 집계는 마지막 완료 경계가 아니라 최초 활성화 시각 이후의 미통지 제보를 조회한다. 아래 과거 ‘제보 FK 없음’과 시간 경계 미해결 기록보다 이 갱신 및 설계 문서 최신 절을 우선한다. 실제 DB 적용·Slack·자동 실행은 여전히 하지 않았다.

## 현재 상태

실제 Slack 전송기 코드는 구현했다. 로컬 가짜 HTTP 응답으로 검증하며 실제 Slack 호출은 하지 않았다. 팀 채널 메시지, Slack 자격증명 조회, 운영 배포·DB 적용·실제 활성화는 하지 않았다. messaging-enabled·consumer-enabled·scheduling-enabled·slack-enabled는 모두 기본 false다. 자동 스케줄러는 구현했으며 실제 활성화는 하지 않았다. 가짜 전송기는 테스트 소스에만 존재한다.

상세 이력은 [설계·검증 기록](slack-submission-notification-design-2026-09-20.md)을 따른다. 과거 절의 미구현 표시는 뒤쪽 최신 구현 절과 이 문서가 우선한다.

## 합의와 구현

- 매일 한국 시간 20시, 활성화 이후 익명·검토 대기 신규 제보를 집계한다. 0건은 전송 없이 EMPTY로 완료한다.
- DB에 최초 활성화 시각을 한 번 보관하고 재시작/재활성화 시 유지한다. 코드에 명시적 activateOnce가 있으나 실제 호출은 검증 DB에서만 했다.
- 작업당 한 행이며 V19의 제보별 완료 기록에 제보 FK와 작업 FK를 남긴다. 최초 활성화 포함·집계 종료 제외로 미통지 익명 PENDING을 조회한다. SUCCEEDED/EMPTY만 작업 생성 경계를 전진시킨다.
- MySQL 커밋 후 RabbitMQ에 jobId를 발행한다. 발행 실패 시 PENDING을 보존하고 중복 생성은 UNIQUE로 막는다.
- 실행권은 조건부 UPDATE·60초·실행 토큰으로 관리한다. 이전 토큰의 늦은 결과 저장은 차단한다.
- 실패하면 10분 기한 내 재시도하고, 기한을 넘는 다음 시도는 FAILED로 보존한다. 전송 실패 재시도 간격은 120초로 설정했다. 발행 예약도 최소 120초이며 실제 시도는 다음 확인 시점으로 늦어질 수 있다.
- 재발행은 PENDING·시각이 된 RETRY_WAIT·만료 PROCESSING을 대상으로 한다. 스케줄러는 한국 시간 20:00~20:10에 5초마다 확인한다. 실제 기한 판단은 DB 시각으로 제한한다.
- 처리기는 실행권 → 실제 익명 PENDING 집계 → 전송 시도 기록 → Sender → 결과 커밋 → AUTO ACK를 연결한다. 실제 Sender는 SlackWebhookSender이며 요청 전체 10초 제한을 적용했다.
- 성공 여부가 불확실하면 누락보다 재전송을 선택한다. 드문 Slack 중복은 허용하며 정확히 한 번 전송은 보장하지 않는다.

## 검증과 환경

- **2026-09-21 최신:** 단위 41개(알림 35 + 제보 접수 6)와 실제 DB/큐 통합 12개, 총 53개 통과. V19 누락 방지/정밀도 검증이 포함된다. 아래 44개는 이전 실행 기록이다. V19까지 검증 DB에만 적용했으며 실제 서비스 DB 적용은 후속이다.

- 최종 실행: `./gradlew.bat notificationDbCheck test --tests 'com.example.demo.notification.*'`.
- MySQL 통합 9개 + 알림 단위 35개 = 44개 통과. 이전 RabbitMQ 독립 검증 7개도 통과했으며 이 44개에는 별도 합산하지 않았다.
- 전용 `midpoint-notification-db`(127.0.0.1:3308)는 검증 후 중지했다. 재개는 `docker start midpoint-notification-db`, 종료는 `docker stop midpoint-notification-db`.
- notification_verify: 작업 DB와 실제 RabbitMQ+가짜 Sender 연결 검증. notification_submission_verify: Flyway V1~V20 전체 적용, 전체 엔티티 validate, 실제 제보 경계·필터·검토 상태 변경·처리기 연결·활성화 보존 검증.
- 테스트 행과 UUID 전용 큐는 정리했다. 전용 DB의 Flyway 시드는 남아 있다. 기존 로컬 DB와 AWS 데이터는 변경하지 않았다.
- RabbitMQ는 `compose.rabbitmq.yml`의 로컬 컨테이너가 실행 중이다. 계정은 Git 제외된 `.env.rabbitmq`에 있고 공유 문서에 값을 넣지 않는다. 독립 검증은 `./gradlew.bat rabbitmqSmoke`.

## 다음 작업 순서

1. 시간 경계 수정: V19와 제보별 완료 기록 방식으로 전환했다. 실제 서비스 반영 전 V19 적용이 필요하다. 활성화 이전 데이터에 이미 손실된 소수점은 복원하지 않는다. 새 접수는 DB 한국 시각을 사용한다.
2. 자동 실행 연결 완료(기본 OFF): 활성화·완료 경계로 일별 작업을 저장한 뒤 발행 예약을 커밋하고 큐에 발행한다. V20 적용이 필요하다.
3. 재발행 연결 완료(기본 OFF): 발행 실패·전송 실패·만료 실행권을 기한 내 재확인한다. 다음 날은 실패 작업 자체를 재사용하지 않고 미통지 제보를 새 작업에 포함한다. 오래된 작업 상태는 이력으로 보존한다.
4. 오류 격리 구현: 처리 예외는 .dlq로 보내며 자동 복귀하지 않는다. DB 미완료 작업은 기존 재발행기가 복구한다. 운영 전에 기존 큐의 DLX 인자 전환과 격리 큐 보관량 점검을 준비해야 한다. 상세 한계와 전환 절차는 설계 문서의 오류 메시지 격리 절을 따른다.
5. Slack Sender 코드와 로컬 HTTP 검증 완료. 실제 채널 전송 시점은 사용자와 별도로 정한다. AWS 비밀 설정·RabbitMQ 경로·DB 마이그레이션/권한·큐 전환·최초 활성화 시각을 준비해야 한다. 재시도 간격은 2분이다. 팀 채널에 임의 테스트 메시지를 보내지 않는다.

## 다음 실행 시 주의

- V16 작업 테이블, V17 실행권, V18 활성화 테이블, V19 제보 정밀도·완료 기록, V20 발행 예약은 실제 서비스 DB에 적용하지 않았다. 향후 마이그레이션 실행 대상이며, 메시징 OFF는 Flyway 실행을 막지 않는다. 기존 파일을 수정하지 않는다.
- 실제 소비 활성화에는 Sender 빈과 `app.notification.retry-delay-seconds`가 필요하다. 성공만 반환하는 기본 전송기를 운영 빈으로 등록하지 않는다.
- 운영 데이터는 AWS 검수 결과가 우선이며 로컬 덤프로 덮어쓰지 않는다.
- 이번 작업 전부터 존재한 배포 문서·이미지 변경은 알림 커밋에 포함하지 않는다. 로컬 AGENTS/CLAUDE/날짜별 세션 인수인계는 기존 Git 제외 정책을 유지하고 이 문서를 Git에 공유한다.

</details>
