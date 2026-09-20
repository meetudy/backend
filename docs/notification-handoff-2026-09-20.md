# Slack 알림 메시지 전송 틀 설계 중 — 인수인계

## 현재 상태

실제 Slack 전송은 아직 구현하지 않았다. 팀 채널 메시지, Slack 자격증명 조회, 운영 배포·DB 적용·실제 활성화는 하지 않았다. messaging-enabled와 consumer-enabled는 기본 false이며 자동 스케줄러도 없다. 가짜 전송기는 테스트 소스에만 존재한다.

상세 이력은 [설계·검증 기록](slack-submission-notification-design-2026-09-20.md)을 따른다. 과거 절의 미구현 표시는 뒤쪽 최신 구현 절과 이 문서가 우선한다.

## 합의와 구현

- 매일 한국 시간 20시, 활성화 이후 익명·검토 대기 신규 제보를 집계한다. 0건은 전송 없이 EMPTY로 완료한다.
- DB에 최초 활성화 시각을 한 번 보관하고 재시작/재활성화 시 유지한다. 코드에 명시적 activateOnce가 있으나 실제 호출은 검증 DB에서만 했다.
- 작업당 한 행, 제보 FK 없이 시간 범위로 조회한다. 시작 포함·종료 제외이며 SUCCEEDED/EMPTY만 완료 경계를 전진시킨다.
- MySQL 커밋 후 RabbitMQ에 jobId를 발행한다. 발행 실패 시 PENDING을 보존하고 중복 생성은 UNIQUE로 막는다.
- 실행권은 조건부 UPDATE·60초·실행 토큰으로 관리한다. 이전 토큰의 늦은 결과 저장은 차단한다.
- 실패하면 10분 기한 내 재시도하고, 기한을 넘는 다음 시도는 FAILED로 보존한다. 간격은 호출자가 1~600초로 지정하며 실제 자동 실행 간격은 미확정이다.
- 재발행은 PENDING·시각이 된 RETRY_WAIT·만료 PROCESSING을 대상으로 한다. 자동 반복 실행은 아직 없다.
- 처리기는 실행권 → 실제 익명 PENDING 집계 → 전송 시도 기록 → Sender → 결과 커밋 → AUTO ACK를 연결한다. 실제 Sender는 없고 요청 전체 10초 제한이 구현 계약이다.
- 성공 여부가 불확실하면 누락보다 재전송을 선택한다. 드문 Slack 중복은 허용하며 정확히 한 번 전송은 보장하지 않는다.

## 검증과 환경

- 최종 실행: `./gradlew.bat notificationDbCheck test --tests 'com.example.demo.notification.*'`.
- MySQL 통합 9개 + 알림 단위 35개 = 44개 통과. 이전 RabbitMQ 독립 검증 7개도 통과했으며 이 44개에는 별도 합산하지 않았다.
- 전용 `midpoint-notification-db`(127.0.0.1:3308)는 검증 후 중지했다. 재개는 `docker start midpoint-notification-db`, 종료는 `docker stop midpoint-notification-db`.
- notification_verify: 작업 DB와 실제 RabbitMQ+가짜 Sender 연결 검증. notification_submission_verify: Flyway V1~V18 전체 적용, 전체 엔티티 validate, 실제 제보 경계·필터·검토 상태 변경·처리기 연결·활성화 보존 검증.
- 테스트 행과 UUID 전용 큐는 정리했다. 전용 DB의 Flyway 시드는 남아 있다. 기존 로컬 DB와 AWS 데이터는 변경하지 않았다.
- RabbitMQ는 `compose.rabbitmq.yml`의 로컬 컨테이너가 실행 중이다. 계정은 Git 제외된 `.env.rabbitmq`에 있고 공유 문서에 값을 넣지 않는다. 독립 검증은 `./gradlew.bat rabbitmqSmoke`.

## 다음 작업 순서

1. 시간 경계부터 정리한다. 기존 제보 created_at은 초 단위 DATETIME, 활성화·작업은 DATETIME(6)이다. 집계 후 늦게 커밋되는 제보가 다음 범위에서 누락되는 문제도 아직 해결하지 않았다.
2. 활성화·마지막 완료 경계를 실제 일별 작업 생성에 연결한다. 범위 계산 함수는 있으나 스케줄러와 동시 생성·누적 복구 조율은 미연결이다. 20:00~20:10 창을 놓치면 다음 날 누적하는 계산을 구현했다.
3. DB 원본 기반 재발행 스케줄러와 다음 날 미완료 범위 재집계를 연결한다. 소비자는 실행권 획득 실패 시 기존 DB 행을 확인하고 ACK하므로 자동 복구가 없으면 수동 재발행이 필요하다.
4. 잘못된 메시지·없는 jobId·DB 장애의 지연 재시도/격리를 설계한다. 현재 오류 재전달은 빠르게 반복될 수 있어 실제 소비를 켜면 안 된다.
5. Slack Sender의 전체 10초 제한·응답 유실·오류 처리를 구현하고 사용자와 실제 채널 전송 시점을 정한다. 재시도 간격도 확정한다. 팀 채널에 임의 테스트 메시지를 보내지 않는다.

## 다음 실행 시 주의

- V16 작업 테이블, V17 실행권, V18 활성화 테이블은 실제 서비스 DB에 적용하지 않았다. 향후 마이그레이션 실행 대상이며, 메시징 OFF는 Flyway 실행을 막지 않는다. 기존 파일을 수정하지 않는다.
- 실제 소비 활성화에는 Sender 빈과 `app.notification.retry-delay-seconds`가 필요하다. 성공만 반환하는 기본 전송기를 운영 빈으로 등록하지 않는다.
- 운영 데이터는 AWS 검수 결과가 우선이며 로컬 덤프로 덮어쓰지 않는다.
- 이번 작업 전부터 존재한 배포 문서·이미지 변경은 알림 커밋에 포함하지 않는다. 로컬 AGENTS/CLAUDE/날짜별 세션 인수인계는 기존 Git 제외 정책을 유지하고 이 문서를 Git에 공유한다.
