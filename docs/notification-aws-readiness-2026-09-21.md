# AWS 알림 배포 준비 점검

## 현재 확인 범위

로컬 코드와 배포 문서 기준 준비 목록이다. AWS 서버 실측 결과가 아니다. 서버 접속 대상 확인 전이며, 실제 Slack 전송·DB 마이그레이션·권한 변경·컨테이너 변경·활성화 시각 저장은 하지 않았다.

기존 배포는 ~/meetudy의 compose.server.yml, compose.app.yml, .env.app을 사용한다. 서버 Compose 파일의 실제 env_file 연결과 실행 컨테이너의 설정은 별도 확인이 필요하다. GitHub Actions는 수동 실행이며 로컬 .env는 배포 산출물에 포함되지 않는다.

## 설정 확인

- .env.app: SLACK_WEBHOOK_URL, RABBITMQ_HOST, RABBITMQ_PORT, RABBITMQ_USERNAME, RABBITMQ_PASSWORD의 존재 여부만 확인한다. 값은 출력하지 않는다.
- NOTIFICATION_MESSAGING_ENABLED, NOTIFICATION_CONSUMER_ENABLED, NOTIFICATION_SCHEDULING_ENABLED, NOTIFICATION_SLACK_ENABLED는 준비 단계에서 모두 false를 유지한다.
- 앱이 Docker 컨테이너 안에 있으면 localhost는 앱 컨테이너 자신이다. 서버 RabbitMQ의 배치 위치와 공유 네트워크를 확인한 뒤 RABBITMQ_HOST를 정한다. 로컬 compose.rabbitmq.yml을 그대로 서버 운영 설정으로 간주하지 않는다.
- 환경파일 변경만으로 실행 중 프로세스 설정이 바뀌지 않는다. 기존 배포 파일·릴리스 override를 유지한 앱 컨테이너 재생성 단계에서 반영한다.
- 전체 docker inspect, docker compose config, env 출력은 비밀값을 드러낼 수 있다. 서비스 이름·컨테이너 상태·선택한 환경변수의 설정 여부만 출력한다.

## DB 확인

앱 런타임 계정으로 CURRENT_USER()와 SHOW GRANTS를 확인한다. 다른 계정 이름을 추측해서 권한을 부여하지 않는다. 적용 버전은 Flyway 이력에서 V16~V20의 성공 여부를 확인한다. 실제 DB 데이터를 로컬 덤프로 대체하지 않는다.

| 대상 | 코드에 필요한 권한 |
|---|---|
| submission_notification_job | SELECT, INSERT, UPDATE |
| submission_notification_receipt | SELECT, INSERT |
| submission_notification_activation | SELECT; activateOnce를 같은 계정으로 호출하면 INSERT, UPDATE도 필요 |
| place_submission | 기존 제보 권한 유지, 집계 SELECT 필요 |

위 표는 권한 점검 기준이며 실행할 GRANT 문이 아니다. 기존 DB 단위 권한으로 이미 충족할 수 있다. 런타임에 DDL 권한이나 DELETE 권한을 새로 부여할 필요는 없다. 스키마 적용은 기존 마이그레이션 전용 계정으로 수행한다.

V19는 place_submission.created_at을 DATETIME(6)으로 변경한다. 배포 전 서버 백업과 기존 데이터/잠금 영향을 검토한다. 활성화 이전 시각의 정밀도 손실은 복원하지 않는다. JPA validate를 통과하기 위한 스키마 적용은 메시징 OFF와 별개다.

## RabbitMQ 확인

- 서버의 RabbitMQ 존재 여부, 버전, 상태, 데이터 볼륨, 재시작 정책, 앱과의 내부 연결을 확인한다. 설치되지 않았다면 서버 자원 확인 후 배치 방식을 결정한다.
- 현재 코드는 기본 vhost /에 접속한다. 다른 vhost를 쓰려면 코드 설정 추가가 필요하다.
- 정상 큐 기본값은 submission.notification, 격리 큐는 submission.notification.dlq다. 큐 타입·durable·DLX 인자·ready/unacked·소비자 수를 확인한다.
- 기존 큐에 DLX 인자가 없으면 같은 이름으로 새 선언할 때 충돌한다. 메시지를 보존한 전환 계획을 세우며 큐/볼륨을 임의 삭제하지 않는다.
- 관리 화면과 AMQP 포트를 외부 전체에 공개하지 않는다. 앱에서 접근 가능한 내부 경로를 준비한다.
- DLQ에는 자동 소비/복귀가 없다. 적재량과 디스크 확인, 조사 후 정리 담당을 정한다. 현재 classic 큐의 dead-letter 전달은 무손실 감사 저장소를 보장하지 않는다.

## 실제 활성화 직전

서버 설정과 스키마/권한, 큐 전환, 최신 코드 배포를 확인하고 사용자와 실제 채널 전송 시점을 정한다. 최초 활성화 시각은 기존 activateOnce 경로로 한 번 저장해 보존해야 한다. 현재 외부 관리 API/운영용 활성화 명령은 없으므로 별도 실행 경로 준비가 필요하다. 일반 공개 API로 만들지 않는다.

Webhook 발급과 로컬 저장은 채널 권한/실제 전송 성공 확인이 아니다. 가짜 HTTP 검증과 실제 채널 전송 검증을 구분한다. 실제 메시지를 보낼 때만 사용자가 정한 시점에 전송을 수행한다.
