> **2026-09-23 문서 대조:** 현재 코드·V16~V20 알림 구조와 대조했다. 전체 스키마는 별점 V21까지이며 알림 스키마/계약을 변경하지 않았다. 아래 9/21 AWS 확인 이후 첫 정기 작업 완료의 추가 증거는 없다. [전체 현황](current-system-status.md).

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
