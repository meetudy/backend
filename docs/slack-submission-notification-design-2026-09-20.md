> **2026-09-23 분류:** 이 문서는 알림 설계 변경 이력이다. 실행 기준은 [현재 알림 계약](notification-current-contract.md)이며 과거 제보 FK 없음·OFF·미배포를 현재 상태로 적용하지 않는다. V21 별점과 별도 ERROR 알림은 [전체 현황](current-system-status.md)을 따른다.

> **2026-09-21 AWS 테스트 서버 확인:** 사용자 제공 터미널 결과와 수신 확인에 따라 V19·V20 적용, 알림 테이블 쓰기 권한, RabbitMQ 정상 기동, 실제 Slack Webhook 수신, 알림 플래그 4개 true 및 정상 큐 소비자 1개를 확인했다. 코드의 기본값 false와 서버 설정 true는 구분한다. 최초 활성화 시각은 DB에 보존하는 정책이다. 첫 정기 20시 작업의 생성→소비→완료 기록까지의 전체 검증은 아직 남아 있다. 아래 날짜별 미적용·OFF 기록은 당시 이력이다.

현재 합의·FK·재시도·배포 상태는 [현행 계약](notification-current-contract.md)을 따른다. 아래는 첫 설계부터의 변경 이력이며 당시 제보 FK 없음·미구현 문구를 현재 구조로 적용하지 않는다.

# 익명 제보 정기 알림 설계 — 2026-09-20

> **2026-09-21 설계 변경 승인:** 시간 범위만으로 누락을 막을 수 없어 제보별 알림 기록을 도입했다. 아래 역사 기록의 제보 FK 미사용·단순 시간 범위 집계보다 문서 끝의 V19 변경 절을 우선한다.

역할: 합의한 알림 정책과 첫 번째 DB 초안을 기록한다. 구현·DB 적용·Slack 연결 완료를 뜻하지 않는다.

## 합의한 범위

- 비동기 처리·큐 학습을 목표에 추가하고 RabbitMQ 도입을 확정했다. 기존 MySQL은 작업 범위·결과 저장, 서버 스케줄러는 매일 실행 시점 결정, RabbitMQ는 작업 전달을 담당한다. 이전의 큐 미도입 결정보다 이 합의를 우선한다.
- 매일 한국 시간(Asia/Seoul) 오후 8시에 신규 익명 제보 중 검토 대기(PENDING) 대상을 집계한다.
- 대상이 있으면 프로젝트 팀 Slack 채널에 알린다. 0건이면 메시지를 보내지 않는다.
- 실패하면 10분 이내 자동 재시도하고, 모두 실패한 범위는 다음 날 오후 8시 작업에 포함한다.
- 집계 작업당 한 행을 저장하고 같은 작업의 재시도는 같은 행을 갱신한다.
- 제보는 기존 place_submission에 저장한다. 알림 작업에 제보 FK를 두지 않고 시간 범위로 조회한다.
- 첫 집계는 알림 활성화 시각부터 시작한다. 활성화 전에 접수된 제보는 PENDING이어도 알림 대상에서 제외한다.

## 첫 집계 시작점 — 사용자 확정

- 최초 window_start는 알림 활성화 시각이다. 시작 포함·종료 제외 범위를 유지한다.
- 예: 9월 20일 15:00 활성화 → 첫 범위는 [9월 20일 15:00, 9월 20일 20:00).
- 활성화가 20:00 이후라면 첫 정기 집계는 다음 날 20:00이다. 20:00 정각 활성화도 빈 범위 작업 대신 다음 날을 첫 종료 시각으로 삼는 안을 추천한다.
- 활성화 시각은 최초 작업 생성 전에도 재시작으로 바뀌거나 사라지지 않게 보관해야 한다. 프로세스 부팅 시각을 매번 새 시작점으로 사용하지 않는다. 보관 방식은 상태·복구 설계에서 정한다.
- 최초 작업이 실패하더라도 다음 작업의 시작점은 활성화 시각을 유지한다. 완료한 작업이 생긴 뒤에는 마지막 완료 경계를 사용한다.
- 실제 활성화 시각은 아직 지정하지 않았으며 이 문서 수정이 기능 활성화를 뜻하지 않는다.

## 첫 번째 초안

RabbitMQ 도입 전 작성한 SQL 초안이다. 큐 발행 확인·소비 ACK·재시도 역할을 설계한 뒤 상태와 컬럼을 재검토한다. 현재 형태로 DB에 적용하지 않는다.

SQL은 `docs/sql/slack_submission_notification_job.draft.sql`에 둔다. Flyway 경로 밖의 검토용 파일이며 실행하지 않았다.

| 컬럼 | 의미 |
|---|---|
| id | 작업 식별자 |
| window_start | 집계 시작 시각, 포함 |
| window_end | 집계 종료 시각, 제외. 해당 날짜 오후 8시 |
| status | PENDING / RETRY_WAIT / SUCCEEDED / FAILED / EMPTY |
| attempt_count | 전송 시도 횟수 |
| next_attempt_at | 다음 시도 예정 시각. 완료 상태에서는 NULL |

- DATETIME은 기존 제보 시각과 같은 한국 로컬 시간 기준으로 해석한다. 시간대는 DB 타입에 담기지 않으므로 스케줄러에서도 Asia/Seoul을 명시한다.
- window_end UNIQUE는 하루 집계 작업 중복 생성을 막는다. 같은 작업을 여러 실행자가 동시에 전송하는 문제는 별도의 잠금/실행 제어가 필요하다.
- status + next_attempt_at 인덱스는 재시도할 작업을 조회하기 위한 것이다.
- SUCCEEDED는 전송 성공, EMPTY는 조회 성공 후 대상 없음이다. 둘 다 완료한 집계 경계로 취급한다. FAILED는 경계를 전진시키지 않는다.
- 다음 날 작업은 마지막 완료 경계부터 새 종료 시각까지 집계한다. 이전 FAILED 행은 실패 기록으로 유지한다.

## 구현 전에 남은 결정

1. 확정된 활성화 시각의 보관 방식과 비활성화 후 재활성화 정책.
2. 재시도 시점 추천안: 20:00 최초, 20:05 및 20:10 재시도. 사용자는 10분 이내 재시도까지 합의했으며 정확한 간격은 추천안이다.
3. 재시도는 같은 시간 범위에서 현재 PENDING을 다시 조회하는 안을 추천한다. 모두 처리됐으면 EMPTY로 완료한다.
4. 서버 중단 중 놓친 오후 8시 작업 및 재시도 기한 복구 정책.
5. 전송과 DB 상태 저장 사이 장애, 응답 유실에 따른 중복 가능성과 실행 잠금. Webhook과 DB를 한 트랜잭션으로 묶어 정확히 한 번 전송한다고 보장하지 않는다.
6. created_at이 범위 안이지만 집계 후 커밋되는 제보가 누락되지 않도록 접수 트랜잭션과 집계 경계의 처리 방법을 서비스 구현 전에 검토한다.

초안은 외부 전송 중 처리 상태(IN_PROGRESS), 잠금 또는 추가 복구 컬럼까지 확정한 운영 스키마가 아니다. 아래 저장 기반 단계에서 V16과 엔티티로 옮겼지만, 소비자 실행·장애 복구는 아직 구현하지 않았다.

## 다음 구현 단계

1. 로컬 RabbitMQ 준비 → 검증 메시지 한 건 발행·소비 → ACK 및 소비 중단 후 재전달 확인.
2. 집계 작업 ID를 메시지로 전달하고 MySQL에 처리 결과를 기록하는 흐름 설계.
3. 재시도 및 다음 날 재집계, Slack 연결. 첫 소비자는 같은 Spring Boot 애플리케이션에서 실행하는 안을 추천한다.

### 로컬 RabbitMQ 준비

- `compose.rabbitmq.yml`에 독립된 검증 환경을 추가했다. 기존 MySQL 서비스 설정을 변경하지 않는다.
- `rabbitmq:4.2.9-management`로 버전을 고정한다. 로컬 개발용 선택이며 운영 배포 전 지원 버전·리소스·업데이트 정책을 다시 확인한다.
- 실행 환경에 RABBITMQ_USERNAME, RABBITMQ_PASSWORD를 지정한다. 실제 자격증명을 코드·문서에 기록하지 않는다.
- 실행: `docker compose --env-file .env.rabbitmq -f compose.rabbitmq.yml up -d --wait`
- 중지: `docker compose --env-file .env.rabbitmq -f compose.rabbitmq.yml stop`
- 관리 화면: http://localhost:15672 · 애플리케이션 AMQP 연결: localhost:5672.
- 초기 계정 환경변수는 빈 볼륨 초기화 때 적용된다. 기존 볼륨이 있으면 환경변수 변경만으로 계정이 바뀌지 않는다.
- 볼륨은 브로커 데이터를 보존한다. 메시지 보존은 이후 durable 큐·persistent 메시지·publisher confirm 설정도 함께 설계한다.
- 로컬 컨테이너 Healthy와 실제 Spring AMQP 연결을 확인했다. 운영 배포는 하지 않았다.

공식 참고: https://www.rabbitmq.com/docs/download · https://www.rabbitmq.com/tutorials/tutorial-two-spring-amqp

### 첫 발행·소비 검증

- 로컬 `.env.rabbitmq`에 개발용 계정과 난수 비밀번호를 생성했다. Git 제외를 확인했고 실제 값을 문서에 기록하지 않는다.
- 최초 검증에서는 `spring-rabbit`을 testImplementation으로 추가했다. 아래 전송 계층 구현 단계에서 implementation으로 전환했다. 버전은 기존 Spring Boot BOM을 따른다.
- 실행: `.\gradlew.bat rabbitmqSmoke`. 일반 테스트/CI는 external 태그로 이 검증을 제외한다.
- `RabbitMqDeliveryIntegrationTest`는 UUID가 붙은 전용 큐를 만들고 발행 확인 → 직접 수신 → NACK/requeue → redelivered 확인 → ACK → 큐 비어 있음 확인을 수행한다. 마지막에 자신이 만든 큐만 정리한다.
- Publisher Confirm은 브로커의 발행 수신 확인, ACK는 소비자의 처리 완료 통지다. NACK/requeue는 재처리를 위해 돌려놓는 동작이다.
- 이 검증은 재전달 원리를 확인한다. 실제 프로세스 종료, durable 메시지 복구, @RabbitListener 기반 비동기 소비, Slack 전송 성공을 검증한 것은 아니다.
- 최초 실행은 브로커 이미지 다운로드가 끝나기 전이라 연결 거절로 실패했다. 브로커 Healthy 확인 후 재실행하여 1개 테스트 통과, BUILD SUCCESSFUL을 확인했다.
- 실제 결과: 발행 확인·수신 성공 → NACK/requeue 후 동일 본문과 redelivered=true 확인 → ACK 후 큐가 비어 있음 확인. 검증 큐는 정리했고 로컬 브로커는 다음 검증을 위해 실행 상태로 둔다.

### 두 번째 검증: @RabbitListener 비동기 소비

- `RabbitMqListenerIntegrationTest` 추가. 같은 rabbitmqSmoke 작업에서 기존 검증과 함께 실행하며 2개 테스트 모두 통과했다.
- 최소 Spring 컨텍스트에서 @EnableRabbit으로 리스너 인프라를 켜고 @Bean으로 연결·컨테이너 설정·소비자를 등록한다. @RabbitListener는 지정한 큐를 구독하여 별도 소비 스레드에서 메서드를 호출한다.
- AUTO ACK는 브로커의 즉시 자동 확인과 다르다. 리스너 메서드가 정상 반환된 뒤 Spring 컨테이너가 ACK한다.
- 생산자 `Test worker`와 소비자 `RabbitListenerEndpointContainer#0-1`가 다른 스레드임을 확인했다. 본문 일치, 리스너 정상 중지 후 큐가 비어 있음도 검증했다.
- 테스트 완료 신호는 CompletableFuture로 기다린다. 신호를 받는 순간만으로 ACK 완료를 단정하지 않고 컨테이너를 정상 중지한 뒤 확인한다.
- 검증 오류의 무한 재전달을 막으려고 defaultRequeueRejected=false를 사용한다. DLQ가 없는 이 검증에서 실패 메시지는 버려질 수 있으므로 운영 재시도 정책으로 복사하지 않는다.
- 최초 실행은 소비/ACK 성공 후 큐 정리 순서 오류로 실패했다. 큐 삭제를 컨텍스트 종료 앞으로 옮겨 수정했다. 실패 실행에서 남은 빈 전용 큐도 정리했다.
- 실제 프로세스 강제 종료, 장애 복구, 지연 재시도, DB·Slack 연동은 여전히 후속이다.

### 알림 전송 계층 구현

- `NotificationMessagingConfig`가 연결·durable 큐·RabbitAdmin·RabbitTemplate·발행자를 등록한다. `NOTIFICATION_MESSAGING_ENABLED` 기본값은 false이며, 활성화한 경우에만 연결 빈을 만든다.
- `NotificationJobPublisher`는 persistent JSON 메시지 `{"jobId":42}`를 발행한다. 기본 exchange에서 큐 이름으로 라우팅한다. 제보 본문이나 비밀값은 메시지에 넣지 않는다.
- Publisher Confirm과 mandatory Return을 함께 확인한다. 브로커가 수신했어도 목적지 큐가 없으면 실패로 처리한다. 확인 대기는 5초이며, 시간 초과는 미발행을 보장하지 않으므로 소비 단계의 중복 방지가 필요하다.
- `RabbitMqPublisherIntegrationTest`에서 기본 비활성화, 정상 발행·persistent 속성, 잘못된 작업 ID, 없는 큐로의 발행 실패를 검증한다. 기존 두 테스트를 포함하여 총 4개 테스트가 통과했다.
- 현재 성공의 의미는 브로커 수신·라우팅 확인이다. DB 저장, 소비자, 스케줄러, 재시도 및 Slack 전송은 아직 연결하지 않았다. 브로커 재시작 시 메시지 복구도 아직 검증하지 않았다.
- 다음 단계는 DB 작업 저장과 발행 사이의 실패 복구를 정하고 작업 상태를 구현하는 것이다. 그 뒤 소비자가 작업 ID로 DB를 조회하고 처리 결과를 저장하도록 연결한다.

### 작업 저장 기반 구현

- `SubmissionNotificationJob`과 `SubmissionNotificationJobRepository`, V16 마이그레이션을 추가했다. 제보 FK 없이 집계 범위를 저장하며, 최초 상태는 PENDING·시도 횟수 0·다음 시도 시각은 범위 종료 시각이다.
- Repository는 저장과 종료 시각 조회, 상태·예정 시각에 따른 제한된 개수의 재발행 후보 조회를 제공한다. 조회 자체가 실행권을 획득하거나 중복 전송을 방지하지는 않는다.
- DB 커밋 후 별도 발행 단계에서 ID를 전달하고, 발행 성공만으로 완료 상태를 기록하지 않는 방향이다. 따라서 발행 전 프로세스가 종료돼도 커밋된 PENDING 작업을 다시 찾을 수 있다. 실제 생성 서비스·발행 반복 실행기는 아직 없다.
- 발행 성공 후에도 소비 전에는 같은 ID가 다시 전달될 수 있다. 소비자의 실행권 확보, 완료 상태 확인 및 발행 간격 제어를 구현하기 전에는 스케줄러를 활성화하지 않는다. Slack 응답 유실 시 중복 가능성도 남는다.
- attempt_count는 향후 소비자의 전송 시도에 사용하며 큐 발행만으로 증가시키지 않는다. 상태 전이 메서드는 후속 단계에서 추가한다.
- DATETIME(6)에 맞춰 마이크로초보다 세밀한 입력은 거부한다. 활성화 시각 저장 시에도 동일 정밀도를 사용해야 한다.
- DB 없이 실행한 `SubmissionNotificationJobTest` 3개가 통과했다. 최초 상태·시각 보존, 빈 범위/역전/누락 거부, DB 정밀도를 넘는 입력 거부를 검증했다.
- V16은 파일만 추가했다. 실제 MySQL 적용·JPA validate·Repository 쿼리 실행은 미검증이다. 다음 Flyway 활성화 서버 기동 시 적용 대상이 되며, 메시징 비활성화 플래그는 마이그레이션 실행을 막지 않는다.
- 다음 단위는 저장 트랜잭션을 종료한 뒤 발행하는 흐름과 동시 작업 생성 시 UNIQUE 충돌 처리를 구현하는 것이다. 실행 잠금·재시도·활성화 경계는 계속 후속 항목이다.

### DB 커밋 이후 큐 발행 연결

- `NotificationJobDispatchService.createAndPublish(start, end)`를 추가했다. 메시징 활성화 시에만 빈을 등록하며, 아직 스케줄러나 HTTP 진입점에서는 호출하지 않는다.
- 기존 `RoomService`와 같은 TransactionTemplate 방식으로 저장한다. REQUIRES_NEW로 호출자의 트랜잭션과 독립 커밋하며, execute가 커밋까지 완료하고 반환한 뒤 발행자를 호출한다. 호출자 트랜잭션이 나중에 롤백돼도 알림 작업은 유지되므로, 제보 접수 트랜잭션 내부가 아닌 정기 집계 진입점에서 사용한다.
- 같은 종료 시각의 작업은 재사용한다. 동시 생성 중 지정된 UNIQUE 제약이 충돌하면 실패 트랜잭션을 종료한 뒤 새 트랜잭션으로 기존 작업을 조회한다. 다른 무결성 위반은 중복으로 취급하지 않는다. 동일 종료 시각에 다른 시작 시각을 요청하면 오류로 처리한다.
- 종료되지 않은 미래 범위는 거부한다. PENDING만 발행하며 RETRY_WAIT·SUCCEEDED·FAILED·EMPTY는 이 진입점에서 발행하지 않는다. 재시도 실행은 별도 후속 단계다.
- DB 커밋 실패 시 발행하지 않는다. 발행 실패는 호출자에게 전달하되 이미 커밋한 작업은 PENDING으로 유지한다. 재호출하면 같은 ID를 발행할 수 있지만 자동 복구 스케줄러는 아직 없다.
- 중복 발행과 소비 시점의 상태 변경 경쟁은 아직 가능하다. 소비자가 DB 상태와 실행권을 확인하도록 연결해야 한다. 이번 변경은 정확히 한 번 Slack 전송을 보장하지 않는다.
- 테스트는 실제 DB 대신 Repository·트랜잭션 관리자·발행자를 대역으로 사용하여 커밋/롤백/발행 순서와 오류 경로를 검증한다. MySQL의 실제 커밋·동시 UNIQUE 충돌·DB와 RabbitMQ 전체 연동 검증은 후속이다.
- 새 서비스 테스트 8개와 기존 엔티티 테스트 3개, 총 11개가 통과했다. 커밋 실패 시 미발행, 발행 실패 시 롤백 없음, 기존 작업 재사용, UNIQUE 충돌 후 새 트랜잭션 조회, 다른 무결성 오류, 범위 불일치·미래 범위·상태별 발행 제한을 확인했다.

### PENDING 작업 재발행 배치

- `NotificationJobRepublishService.republishDue(limit)`를 추가했다. 한 번 호출할 때 1~100건을 조회하며, 개별 발행 실패 뒤에도 다음 작업을 계속 처리한다. 반환값은 후보 수·브로커 확인 성공·발행 실패·건너뜀 건수다. 성공 건수는 Slack 전송 성공이 아니다.
- 조회 조건은 PENDING, next_attempt_at 도래, 집계 종료부터 10분 이내다. 기한 경계는 포함한다. 만료 작업을 쿼리에서 제외하여 오래된 작업이 첫 페이지를 점유하지 않게 한다. 기한은 발행 시작 직전에 검사하며 네트워크 응답 완료 시각까지 보장하지 않는다.
- 후보 ID를 얻은 뒤 작업마다 새 조회 트랜잭션으로 상태·예정 시각·기한을 다시 확인하고, 조회 트랜잭션 종료 후 발행한다. 조회 후 변경될 수 있는 경쟁 조건은 소비자 실행권 검증으로 해결해야 한다.
- RETRY_WAIT와 완료/실패 상태는 이 처리에서 발행하지 않는다. 발행 성공·실패 모두 DB 상태와 attempt_count를 변경하지 않으므로, 재호출하면 같은 PENDING ID가 다시 발행될 수 있다.
- 자동 실행, 호출 간격 제한, 여러 서버의 동시 발행 방지는 아직 없다. 소비자 중복 처리 방지 전에는 반복 스케줄러를 켜지 않는다. 기한이 지난 PENDING 작업은 그대로 보존하며 다음 날 범위 재집계는 후속이다.
- 조회는 read-only REQUIRES_NEW로 분리한다. 예상된 발행 불가 오류만 개별 실패로 집계하고 다른 예외는 호출자에게 전달한다. DB 조회 실패 시 배치를 중단하며 앞서 발행한 메시지는 취소되지 않는다.
- 실제 DB 쿼리·RabbitMQ 통합 실행은 미검증이다. Repository/트랜잭션 관리자/발행자 대역으로 상태·기한 경계·실패 격리를 검증한다.

### 소비자 실행권과 완료 기록

- 사용자 합의: 성공 여부가 불확실하면 누락보다 재전송을 선택하고 드문 중복 알림을 허용한다. 실행권 60초, Slack 요청 전체 타임아웃 목표 10초. 실행권 연장은 우선 제외한다.
- V17에 PROCESSING 상태와 execution_token(VARCHAR 36), lease_until(DATETIME 6)을 추가했다. PROCESSING에서만 토큰과 만료 시각이 존재하고, next_attempt_at은 NULL이다. 기존 V16은 수정하지 않았다.
- `NotificationJobExecutionService.tryAcquire(jobId)`는 조건부 UPDATE가 1행을 바꾸고 커밋된 경우에만 실행 토큰을 반환한다. 미도래 RETRY_WAIT, 유효한 PROCESSING, 완료 상태, 없는 작업, 집계 종료 후 10분을 지난 작업은 획득하지 못한다. 만료된 PROCESSING은 기한 내에서 새 토큰으로 인계할 수 있다.
- 실행권 기준은 DB의 UTC_TIMESTAMP(6)를 한국 로컬 시각으로 변환한 값이다. 애플리케이션 서버별 시계 차이에 의존하지 않는다. 짧은 REQUIRES_NEW 트랜잭션으로 처리하며, 트랜잭션 타임아웃을 5초로 설정한다. DB 잠금 대기와 커밋 지연을 포함한 실제 남은 실행 가능 시간은 소비자 연결 시 확인해야 한다.
- `complete(execution, outcome)`은 현재 토큰·PROCESSING 상태·아직 만료되지 않은 실행권을 조건으로 SUCCEEDED 또는 EMPTY를 기록하고 실행권을 비운다. 0행이면 완료 기록이 거절된 것이며, Slack 자체의 성공 여부를 판정한 것은 아니다.
- 실행권 획득만으로 attempt_count를 증가시키지 않는다. 실제 전송 시도 횟수 기록과 실패 시 RETRY_WAIT 전이는 후속이다. 오래된 소비자의 DB 기록은 차단하지만 이미 전달된 Slack 메시지는 취소하지 못한다.
- 아직 @RabbitListener·Slack 호출·ACK/NACK는 연결하지 않았다. 실행권 획득 실패를 무조건 ACK해도 된다는 뜻이 아니다. 상태별 ACK 정책, 만료 PROCESSING 재발행 후보 조회, 실패 재시도 및 다음 날 재집계는 후속이다. 현재 재발행 배치는 계속 PENDING만 조회한다.
- V17은 파일만 추가했으며 실제 DB에 적용하지 않았다. 다음 Flyway 활성화 서버 실행 시 V16/V17이 적용 대상이다. 테스트는 Repository 대역을 사용한 서비스 경계 검증으로, 실제 MySQL 조건부 UPDATE·CHECK·동시 실행과 JPA validate 검증을 대신하지 않는다.

### 실제 MySQL 검증 및 실패 복구 연결 (최신)

- 별도 로컬 컨테이너 `midpoint-notification-db`의 127.0.0.1:3308/notification_verify에서 V16·V17 SQL을 직접 실행하고 알림 엔티티의 Hibernate validate 및 실제 Spring Data Repository 쿼리를 검증했다. 기존 로컬 DB와 AWS는 변경하지 않았다. 이는 전체 프로젝트 Flyway 이력/전체 엔티티 검증을 의미하지 않는다.
- `NotificationJobExecutionService.fail(execution, delaySeconds)`를 추가했다. 현재 토큰과 유효한 실행권을 가진 소비자만 RETRY_WAIT 전환과 다음 시각 기록을 할 수 있다. 재시도 예정 시각이 window_end+10분을 넘으면 FAILED로 저장한다. 두 경우 모두 실행권을 비운다. 이미 만료된 주인은 수정할 수 없으며 만료 작업 복구로 넘긴다.
- delaySeconds는 1~600초로 제한하며 호출자가 지정한다. 실제 자동 실행의 간격은 아직 미확정이다. 테스트에서 사용하는 60초는 제품 재시도 간격 합의가 아니다.
- 재발행 조회와 발행 직전 재확인은 PENDING, 예정 시각이 된 RETRY_WAIT, lease_until이 지난 PROCESSING을 포함한다. 유효한 PROCESSING과 완료·FAILED는 제외한다. 집계 후 10분 기한은 유지한다.
- 후보 조회는 실행권을 넘기지 않는다. 새 메시지를 받은 소비자가 acquireExecution으로 새 토큰을 얻어야 한다. 동일 작업이 여러 번 발행되어도 실행권 검사가 최종 실행 주인을 정한다.
- attempt_count는 이번 단계에서 변경하지 않는다. 실제 Slack 시도 기록은 소비자 연결 시 추가한다. FAILED 및 기한 초과 미완료 작업은 보존하며, 다음 날 범위 재집계는 아직 구현하지 않았다.
- `notificationDbCheck`의 실제 MySQL 테스트 5개: 동시 소비자 중 1명만 획득, 만료 작업 재발행·새 토큰 인계·옛 토큰 완료/실패 거부, 실패 시 실행권 해제·미도래/도래 재시도 구분, 기한 초과 FAILED/만료 작업 제외, 발행 실패 후 실제 커밋된 PENDING 보존.
- 검증 환경 준비: `docker run --detach --name midpoint-notification-db --publish 127.0.0.1:3308:3306 --env MYSQL_ALLOW_EMPTY_PASSWORD=yes --env MYSQL_DATABASE=notification_verify mysql:8.0`. 이 빈 비밀번호 설정은 외부 공개하지 않는 일회성 검증 컨테이너에만 사용한다. 기존 컨테이너 재사용 시 `docker start midpoint-notification-db`.
- 실행: `.\\gradlew.bat notificationDbCheck` 및 `.\\gradlew.bat test --tests 'com.example.demo.notification.*'`. 검증 코드는 주소·스키마가 고정되어 있으며 전용 테이블의 테스트 행만 정리한다. 실행 완료 후 `docker stop midpoint-notification-db`로 중지한다.
- DB→재발행 서비스→발행자 호출까지 실제 DB로 확인했으며, 발행자는 대역이다. 실제 RabbitMQ와 Slack을 함께 묶은 종단 검증·@RabbitListener/ACK·자동 스케줄러는 아직 없다.
- 최종 결과: MySQL 통합 5개 + 알림 단위 테스트 22개, 총 27개 통과. 전용 테이블의 검증 행 정리 완료.

### RabbitMQ 소비 연결 — Slack 전송 제외

- 사용자 요청에 따라 팀 Slack 채널 전송 없이 소비 전달 계층만 연결했다. Slack 자격증명 조회·Webhook 호출·팀 알림은 수행하지 않았다.
- `NotificationJobConsumer`는 발행자의 양수 jobId JSON 계약을 검증해 Handler로 전달한다. Handler가 정상 반환하면 컨테이너 AUTO ACK, 예외는 재전달한다. DB 성공/EMPTY로 바꾸는 가짜 기본 Handler는 두지 않았다.
- `NotificationConsumerConfig`는 messaging-enabled와 consumer-enabled가 모두 true이고 Handler가 등록되어야 동작한다. 소비 플래그 기본값은 false다. Handler 없이 활성화하면 기동이 실패한다. 처리량은 소비자 1개·prefetch 1이며 종료 유예는 15초다.
- 이번 단계의 Handler는 연결 계약이다. 실제 실행권 획득·Slack 처리·DB 결과 저장을 수행하는 Handler는 아직 없다. 이후 완료/재시도 상태가 확정된 뒤 정상 반환해야 한다. 실행권 없음의 원인별 ACK 정책도 후속이다.
- 현재 예외 재전달에는 지연/격리가 없어 잘못된 메시지나 반복 오류가 빠르게 반복될 수 있다. 실제 소비 활성화 전 실패 대기 및 오류 메시지 격리 정책을 연결해야 한다. 기본 OFF와 Handler 미등록 상태를 유지한다.
- `RabbitMqConsumerIntegrationTest`는 UUID 전용 큐와 테스트 Handler로 기본 비활성화, 수신 후 ACK, 처리 중 중지 시 메시지 반환·redelivered를 검증한다. 중단 검증에서만 종료 유예를 1초로 줄이며 그 과정의 채널 종료 경고는 의도한 장애 주입 결과다. 검증 후 리스너 중지·전용 큐 삭제를 수행한다.
- 단위 테스트는 정상 ID 전달, 잘못된 계약 거부, 처리 예외 전파를 검증한다. DB와 실제 소비자를 묶은 검증 또는 Slack 종단 검증을 수행한 것은 아니다.

### 실제 처리기 연결과 가짜 전송기 검증 (최신)

- `NotificationJobHandler`가 소비자의 Handler를 구현한다. 실행권 획득 → 집계 → 전송 시도 기록 → Sender → 완료/실패 DB 커밋 → 정상 반환/AUTO ACK 순서다. 0건은 전송/시도 증가 없이 EMPTY로 완료한다.
- 집계 메서드는 PlaceSubmissionRepository에 추가했다. ANONYMOUS·PENDING·created_at 시작 포함/종료 제외 조건이다. 집계는 짧은 조회 트랜잭션에서 수행하며 전송 중 DB 트랜잭션을 유지하지 않는다. 활성화 경계 생성 및 늦은 제보 커밋 문제는 여전히 후속이다.
- Sender는 명시적으로 주입한다. 실제 네트워크 전송 구현이나 기본 성공 빈을 등록하지 않았다. `FakeNotificationSender`는 src/test에만 있어 운영 데이터에 가짜 성공을 기록하지 않는다. 실제 소비 활성화에는 Sender 빈과 app.notification.retry-delay-seconds(1~600)가 필요하며 기본 OFF는 유지한다.
- 전송 직전 beginAttempt가 현재 토큰, 남은 실행권 10초 초과, 집계 후 10분 기한을 검사하고 attempt_count를 증가시킨다. 횟수는 전송 시작 의도 기록이며, 이 커밋 직후 프로세스가 죽으면 실제 호출 없이 증가할 수 있다. Sender의 전체 요청 10초 제한은 실제 전송기 구현의 필수 계약이며 아직 네트워크 타임아웃 코드는 없다.
- 전송 false/예외는 fail로 RETRY_WAIT 또는 FAILED를 커밋하고 반환한다. 전송 성공 후 완료 저장 실패는 전송 실패로 덮어쓰지 않고 예외로 전달한다. 소유권 상실로 결과 갱신이 거절돼도 정상 완료로 반환하지 않는다.
- 실행권 획득 실패 시 DB 행 존재를 확인하고 ACK한다. 완료·다른 소비자 처리 중·미도래·기한 초과 작업은 DB가 원본이며 재발행/다음 날 집계가 복구를 맡는다. 현재 자동 복구 스케줄러가 없으므로 자동 활성화하지 않는다. DB 행이 없거나 조회 실패 시 예외를 전달하며 오류 격리는 후속이다.
- 실제 MySQL+RabbitMQ+소비자+처리기+가짜 전송기로 중복 작업 2회 전달 시 전송 1회, 성공 DB 저장과 ACK, 실패→RETRY_WAIT→재발행→성공, 0건 EMPTY를 확인했다. 전용 큐/DB만 사용하고 Slack/팀 메신저는 호출하지 않았다.
- 위 연결 검증에서 제보 Repository의 집계 결과는 3건/0건 대역이다. 실제 제보 데이터 집계 SQL의 정확도·전체 JPA 스키마·스케줄러·외부 전송까지 검증했다는 뜻이 아니다.
- MySQL/큐 통합 테스트 6개와 알림 단위 테스트 31개, 총 37개 통과. 테스트 행과 전용 큐 정리 후 검증 DB를 중지한다.

### 실제 제보 집계·활성화 시각 보존·범위 계산 (최신)

- 사용자 확정: 최초 활성화 시각을 DB에 한 번 저장하고 재시작/껐다 켜기에도 유지한다. V18에 단일 행 테이블 submission_notification_activation을 추가했다. 마이그레이션은 빈 테이블만 생성하고 자동 활성화하지 않는다.
- `NotificationActivationService.activateOnce()`를 명시적으로 호출할 때만 DB 한국 시각을 저장한다. 동일 키의 중복 호출은 기존 activated_at을 바꾸지 않는다. 실제 서비스 활성화 호출이나 외부 API는 추가하지 않았다.
- `dueWindow()`는 활성화 시각과 SUCCEEDED/EMPTY 작업의 마지막 종료 경계를 읽어 범위를 계산한다. FAILED/미완료는 시작점을 전진시키지 않는다. 활성화 테이블을 갱신하는 설정이나 종료 시각 기록은 없다.
- `NotificationWindowPlanner`는 한국 로컬 시각 기준 당일 20:00~20:10(양끝 포함)에만 범위를 반환한다. 활성화가 당일 20:00 정각 또는 이후이면 다음 날부터다. 기한을 놓치면 다음 날 같은 시작점에서 누적 집계하는 기본 동작이며 자동 스케줄러 연결은 후속이다.
- 전용 컨테이너의 별도 notification_submission_verify DB에 실제 Flyway V1~V18을 적용했고 전체 엔티티 Hibernate validate를 통과했다. 테스트 수동 EntityManagerFactory에도 서버와 같은 snake_case 명명 규칙을 적용했다. 기존 로컬 DB/AWS는 변경하지 않았다.
- 실제 PlaceSubmissionRepository로 시작 포함·종료 제외, ANONYMOUS/PENDING만 집계, GDG/ADMIN/SYSTEM 및 승인/반려 제외, 집계 사이 승인 시 제외를 검증했다. 정상 DB 검토 제약에 맞춰 검토자·검토 시각·승인 장소 또는 반려 사유도 함께 저장했다.
- 실제 제보 2건 집계 → 실제 처리기/DB 실행권 → 가짜 Sender → SUCCEEDED까지 검증했다. 기존 실제 RabbitMQ+DB 처리 검증도 함께 재실행했다. Slack은 호출하지 않았다.
- 활성화 전 미존재 상태와 새 서비스 인스턴스에서 최초 시각 보존을 실제 DB로 확인했다. 범위 계산 테스트는 첫날·20시 직전/정각·20시 이후 활성화·미완료 누적·완료 경계·10분 기한을 다룬다.
- 결과: MySQL 통합 9개 + 알림 단위 35개 = 44개 통과. 추가한 제보·알림 작업·활성화 검증 행을 정리했으며 전용 컨테이너는 중지한다. Flyway 시드만 전용 DB에 유지한다.
- 제한: 기존 place_submission.created_at은 DATETIME(초 단위)다. 이번 실제 집계 경계 검증도 초 단위이며, 마이크로초 활성화 경계와 기존 저장 정밀도의 관계는 실제 활성화 전 정리해야 한다. 제보가 범위 안 시각으로 생성됐지만 집계 뒤 커밋되는 누락 문제 역시 아직 해결하지 않았다. 자동 스케줄러·다음 날 범위 생성의 동시 실행 제어를 연결하기 전에 이 경계를 확정해야 한다.

### 2026-09-21: 늦은 커밋 누락 방지와 시간 정밀도 수정

- 변경 전 실제 MySQL 두 연결로 재현: 19:59:59 제보를 미커밋 상태로 두면 당일 집계 0건, 커밋 후 이전 범위는 1건이지만 다음 날 시간 범위는 0건이다. 기존 DATETIME의 마이크로초 손실도 별도 재현했다.
- 사용자가 제보별 알림 기록 추가를 승인했다. V19의 submission_notification_receipt는 submission_id PK/FK, job_id FK로 구성한다. 기존 '제보 FK 없는 시간 범위만 사용' 설계는 폐기한다.
- 집계는 최초 활성화 시각 <= created_at < 해당 작업 종료 시각의 ANONYMOUS/PENDING 중 완료 기록이 없는 ID를 조회한다. 마지막 완료 시각은 일별 작업 생성 계산에만 쓰며 집계 대상의 하한으로 사용하지 않는다. 늦게 커밋된 제보는 다음 집계에서 다시 보인다.
- 처리기는 조회한 ID 목록을 불변 목록으로 보관해 그 개수만 전송한다. 성공 시 현재 실행 토큰을 검사한 작업 완료 UPDATE와 선택 ID의 완료 기록 INSERT를 하나의 트랜잭션에서 커밋한다. 전송 중 들어온 제보를 시간 범위 UPDATE로 함께 완료 처리하지 않는다.
- 완료 기록 INSERT가 FK/UNIQUE 위반 등으로 실패하면 작업 완료 상태와 앞서 INSERT한 기록도 롤백한다. Slack과 DB 사이의 응답 유실에 따른 중복 가능성은 기존 합의대로 남는다. 제보 완료 기록은 이후 정상 집계의 재전송을 막는다.
- 0건은 EMPTY만 기록한다. 이후 늦게 커밋된 제보는 완료 기록이 없으므로 다음 작업에서 찾는다. 실패 시 제보별 완료 기록을 남기지 않으며 기존 RETRY_WAIT/FAILED 정책을 유지한다.
- V19에서 created_at을 DATETIME(6)으로 변경했다. 새 익명 접수는 저장 트랜잭션 안에서 DB의 UTC_TIMESTAMP(6)+9시간을 조회해 기록하므로 활성화와 같은 시계/정밀도를 쓴다. 이는 접수 기록 시각이지 커밋 시각은 아니다. 활성화 전에 접수 기록 시각을 얻은 요청은 이후 커밋돼도 제외한다.
- 기존 초 단위 데이터는 값이 보존되며 과거 소수점 손실은 복구할 수 없다. 실제 활성화는 V19 적용 후 수행한다. API 응답 구조는 바뀌지 않았다.
- 실제 DB 회귀 검증: 늦은 커밋의 새 집계 포함, 마이크로초 보존 및 1마이크로초 활성화 경계, 전송 중 새로 커밋된 제보의 미통지 유지, 완료 기록 실패 시 전체 롤백. 기존 실제 RabbitMQ+DB+가짜 전송기 흐름과 제보 접수 테스트도 재실행했다.
- 검증 DB만 V19를 적용했다. 기존 개발 DB·AWS·Slack에는 적용/접근하지 않았고 자동 실행도 OFF다. 코드 커밋/push는 이번 단계에서 하지 않았다.
- 최종 결과: 단위 41개(알림 35 + 제보 접수 6), DB/큐 통합 12개, 총 53개 통과. 검증용 제보/완료 기록/작업/활성화 행과 큐 정리 후 전용 MySQL을 중지했다.

## 2026-09-21 자동 실행 연결 (기본 OFF)

- `NotificationSchedule`: 한국 시간 20:00~20:10에 5초 간격으로 확인한다. 실제 실행 가능한 종료 기한은 범위 계산과 DB 조건이 제한한다. cron은 20:10:55까지 호출되지만 20:10:00 이후 dueWindow는 비어 작업을 시작하지 않는다.
- 활성화 행이 없으면 아무 작업도 만들지 않는다. 최초 활성화 시각은 명시적 activateOnce로만 저장하며 스케줄러가 활성화하지 않는다.
- 먼저 ensureSaved로 작업을 독립 커밋하고, 재발행기가 발행 예약을 별도 커밋한 뒤 RabbitMQ에 전송한다. 기존 수동 createAndPublish는 예약 제한을 우회하므로 자동 실행 경로에서는 호출하지 않는다.
- V20 `publish_not_before`: 조건부 UPDATE 성공자만 발행하며 다음 발행은 최소 120초 뒤다. 발행 직전 프로세스가 종료돼도 예약 만료 후 복구한다. 큐 발행 예약은 소비자 실행권과 별개다.
- 전송 실패도 120초 뒤 재시도한다. 확인 간격·처리 지연 때문에 정확히 2분마다 또는 총 5회를 보장하지 않는다. 20:10을 넘겨 새 전송을 시작하지 않으며 이미 시작한 외부 전송의 완료 시점까지 보장하는 뜻은 아니다.
- 다음 날은 활성화 이후 미통지 익명 PENDING 제보를 새 작업으로 집계한다. 이전 실패 작업은 이력으로 남긴다. 성공 제보는 V19 완료 기록으로 제외한다.
- 실제 Slack Sender·잘못된 큐 메시지 격리는 후속이다. messaging/consumer/scheduling 모두 기본 false다. Sender 없이 운영 소비를 켜지 않는다.
- 검증은 스케줄 메서드를 직접 호출한다. 실제 오후 8시 대기 실행이나 운영 활성화는 하지 않았다. DB 시나리오는 전용 스키마, 전송은 가짜 전송기를 사용한다.

최종 검증: 단위 46개 + 실제 DB/큐 통합 15개 = 61개, 실패 0. 동시 예약 1명만 성공, 실패 발행 쿨다운·재시도, 다음 날 미통지 제보의 새 작업 완료를 검증했다. 전용 MySQL은 검증 후 중지했다. 운영 배포·커밋·push는 하지 않았다.

## 2026-09-21 오류 메시지 격리

사용자 합의: 처리 불가능한 메시지는 별도 격리 큐에 보관하고 정상 큐로 자동 복귀시키지 않는다.

- 정상 큐: `app.notification.queue`(기본 `submission.notification`). 격리 큐: 같은 이름에 `.dlq`를 붙인다. 둘 다 durable이며 격리 큐에는 소비자·TTL·복귀 DLX를 설정하지 않는다.
- 정상 큐의 `x-dead-letter-exchange`는 기본 exchange(`""`), routing key는 격리 큐 이름이다. 기본 재전달은 유지하고 ErrorHandler에서 처리 예외에만 AmqpRejectAndDontRequeueException을 던져 격리한다. 전역 defaultRequeueRejected=false는 종료 중 미완료 전달까지 격리하므로 사용하지 않는다.
- 형식 오류는 `NOTIFICATION_MESSAGE_INVALID`, DB 조회가 성공했지만 행이 없으면 `NOTIFICATION_JOB_NOT_FOUND`다. DB 조회 예외를 작업 없음으로 바꾸지 않는다.
- DB 장애·결과 저장 실패도 해당 전달을 진단용으로 격리한다. DB의 PENDING/RETRY_WAIT/만료 PROCESSING은 기존 스케줄러가 최소 2분 간격과 10분 기한 내 재발행한다. 기한 밖 미통지 제보는 다음 날 새 작업에 포함한다. DLQ 메시지를 자동 재발행하는 방식은 아니다.
- 기록된 Slack 전송 실패는 정상 반환/ACK하고 DB RETRY_WAIT/FAILED로 남는다. 모든 외부 전송 실패를 DLQ로 보내는 것은 아니다. 소비 도중 연결 종료로 ACK하지 못한 메시지는 RabbitMQ가 정상 큐에 재전달할 수 있다.
- 오류 로그에는 코드 또는 예외 종류만 남긴다. 임의 본문과 예외 원문은 로그에 출력하지 않는다. DLQ에는 브로커 원본 본문과 `x-death`(원본 큐·거절 사유·횟수 등)가 남으며 접근 권한을 제한해야 한다.

### 큐 설정 전환과 보관의 범위

기존 큐에는 DLX 인자가 없을 수 있다. 같은 이름의 큐에 다른 선언 인자를 넣으면 PRECONDITION_FAILED가 발생한다. 이번 검증은 실행별 UUID 큐만 사용하며 기존 큐를 삭제하거나 운영 설정을 변경하지 않는다.

운영 전환 시 발행/소비를 멈추고 기존 큐의 ready/unacked와 DB 미완료 작업을 확인한다. 메시지가 남아 있는 큐를 바로 삭제하지 않는다. 기존 메시지를 보존한 채 새 이름의 큐로 전환하거나, 비어 있고 삭제가 승인된 큐만 재선언한다. 기존 큐 이름에 브로커 policy만 추가해도 현재 코드의 선언 인자 차이가 해결되는 것은 아니다. 향후 policy 방식으로 옮길 때는 코드의 해당 x-arguments 제거도 함께 해야 한다.

현재 classic 큐의 기본 dead-letter 전달은 대상 큐 장애 시 유실 가능성이 있어, 격리 보관을 무손실 감사 저장소로 보장하지 않는다. 정상 작업의 복구 원본은 MySQL이다. 원본 오류 메시지까지 무손실 보관이 필수라면 quorum 큐의 at-least-once dead-lettering 또는 발행 확인 후 ACK하는 별도 전달 방식을 추가 설계한다. 공식 근거: https://www.rabbitmq.com/docs/dlx (Safety / Re-Publishing with Publisher Confirms).

DLQ는 자동 삭제하지 않으므로 운영 중 건수·디스크 사용량을 확인하고 원인 조사 후 수동 정리한다. 보관 기간 확정·자동 정리·일괄 재처리 UI는 후속이다. Spring 설정 근거: https://docs.spring.io/spring-amqp/reference/amqp/exception-handling.html . 실제 Slack·운영 소비·스케줄링은 기본 OFF를 유지한다.

중단 검증에서 발견한 Codex 구현 오류: 처음에는 전역 defaultRequeueRejected=false를 설정했다. 실제 브로커 x-death에서 종료 중 미완료 메시지도 rejected로 DLQ에 들어간 것을 확인했다. 타이밍만의 문제라는 초기 추정은 잘못이었다. 기본 재전달을 true로 복원하고 실제 처리 예외만 ErrorHandler에서 격리하도록 수정했다. 테스트는 연결 종료를 명시하고 이전 처리기를 대기시킨 채 정상 큐 재전달과 DLQ 미적재를 확인한 뒤 처리기를 해제한다. 사용자 오답이 아니므로 question.md에 기록하지 않는다. 최초 RabbitMQ 연결 실패는 로컬 컨테이너 중지 상태였고 시작 후 재검증했다.

학습/글감: **격리된 메시지와 재시도할 작업을 구분한 이유** — 오류 전달은 DLQ에 보관하면서 MySQL의 작업 상태로 복구하는 선택을 설명할 수 있다. 형식 오류·작업 없음·DB 장애 3건을 각각 한 번 격리하고 다음 정상 메시지가 진행되는 검증, DB 재발행 후 완료 결과를 사례로 쓸 수 있다.

최종 격리 검증: 단위 47개 + DB/큐 통합 15개 + RabbitMQ 8개 = 70개 통과(실패 0). 실행: ./gradlew.bat notificationDbCheck rabbitmqSmoke test --tests 'com.example.demo.notification.*' --tests 'com.example.demo.place.PlaceSubmissionServiceTest'. 검증용 UUID 정상/격리 큐와 테스트 행은 정리했고 전용 MySQL은 중지했다. 로컬 RabbitMQ는 실행 중이다. 실제 Slack 전송·운영 활성화·기존 큐 변경·커밋·push는 하지 않았다.

## 2026-09-21 Incoming Webhook 전송기 구현

- 사용자는 URL을 로컬 .env에 저장했다고 알렸다. Codex는 실제 .env 값 조회나 Slack 호출을 하지 않았다.
- SlackNotificationConfig가 SLACK_WEBHOOK_URL을 읽는다. messaging-enabled, consumer-enabled, slack-enabled가 모두 true일 때만 실제 Sender 빈을 등록한다. 새 NOTIFICATION_SLACK_ENABLED는 기본 false이며 .env.example에는 빈 URL과 false 예시만 추가했다. 기존 사용자 .env는 수정하지 않았다.
- SlackWebhookSender는 JSON text에 한국 시간 집계 종료 시각과 미통지 제보 건수를 보낸다. 제보자/장소 정보·원본 제보 내용·jobId·멘션은 넣지 않는다. 메시지 문구는 “검토가 필요한 미통지 제보가 N건 있습니다. 관리자 화면에서 확인해 주세요.”다.
- HTTP 200 + trim한 본문 ok만 성공이다. HTTP 오류·예상 밖/빈 본문·연결 실패·타임아웃·1KiB 초과 본문은 false로 반환해 기존 DB 실패 처리를 이용한다. HTTP 클라이언트 내부 재시도와 리다이렉트는 껐다.
- 연결 제한 3초, 전체 반응형 요청(응답 본문까지) 제한 10초. 타임아웃은 요청 취소를 시도하지만 Slack이 이미 처리했는지는 확정할 수 없다. 기존 합의대로 이후 재시도의 중복 가능성을 허용한다.
- 운영 URL은 https://hooks.slack.com/services/... 형식만 허용한다. 잘못된 URL을 포함한 파싱 예외나 WebClient 예외 원문은 출력/전달하지 않는다. 오류 코드는 NOTIFICATION_SLACK_CONFIGURATION_INVALID이며 실제 URL을 보여주지 않는다.
- 단위 검증은 JDK 로컬 HTTP 서버(127.0.0.1)와 가짜 설정만 사용한다. 실 Slack URL의 유효성·채널 권한은 아직 검증하지 않았다. 성공, HTTP 오류/429, 리다이렉트 미추적, 빈/이상/과대 본문, 헤더/본문 지연, 0건 미전송, 기본 OFF, 명시적 빈 연결을 확인한다.
- 다음 운영 준비: AWS .env.app에 URL·RabbitMQ 연결 설정 준비, compose.app.yml의 env_file 전달 확인, V16~V20/권한 확인, 기존 정상 큐 DLX 전환, 최초 활성화 시각과 실제 전송 시점 합의. URL만 저장한 상태에서는 자동 실행하지 않는다. RabbitMQ 컨테이너 내부 주소와 런타임 DB 권한도 별도 확인이 필요하다.
- Slack 공식 성공 응답/비밀 URL 기준: https://docs.slack.dev/messaging/sending-messages-using-incoming-webhooks/ .

전송기 최종 검증: 단위 테스트 56개(전송기/설정 신규 9개 포함) 실패 0. 이번에는 DB/큐 통합 23개를 재실행하지 않았으며 이전 70개 통과 기록과 구분한다. 실제 .env 값 열람·Slack 전송·운영 배포·커밋·push는 하지 않았다.
