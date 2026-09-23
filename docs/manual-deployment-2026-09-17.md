> **2026-09-23 배포 현황:** AWS V21·상세/도보·별점 HTTP 확인 및 ERROR Slack 활성화/별도 시험 프로세스 수신까지 기록됐다. 정기 알림의 첫 작업→완료 기록, 프론트 전체 연동, 최신 1분 캐시 배포는 미확인이다. [현재 상태](current-system-status.md). 아래 최초 준비 절차는 신규 환경용이며 이미 적용한 SQL·계정 준비를 무조건 반복하지 않는다.

> **2026-09-24 V23 후속:** API를 유지하면서 13개 테이블로 정리했다. V22·V23 배포 전 대상 DB 확인·쓰기 중지·백업과 실패 시 처리 기준은 [V23 기록](schema-simplification-v23-2026-09-24.md)을 따른다. 개발/AWS DB에는 아직 적용하지 않았다.

> **2026-09-21 알림 배포 확인:** 사용자 터미널 결과 기준 V20 적용·RabbitMQ 기동·Slack Webhook 수신·알림 플래그 4개 true 및 소비자 연결 확인. 첫 정기 전체 실행은 후속 확인. [.env.app·권한·큐 확인 기록](notification-aws-readiness-2026-09-21.md)을 따른다.

# Lightsail 테스트 서버 수동 GitHub Actions 배포

## 범위와 합의

사용자 합의: AWS에서 관리자가 승인·수정한 장소 정보를 우선한다. 로컬 DB 덤프를 AWS에 복원하거나 기존 장소를 로컬 값으로 무조건 덮어쓰지 않는다. 이 배포는 Git에 기록된 애플리케이션과 Flyway SQL만 전달한다. 향후 데이터 SQL도 관리자 검수 결과 보존 여부를 검토해야 한다. Flyway 자체가 어느 데이터가 더 중요한지 판별해 주지는 않는다.

첫 단계는 `main`의 수동 실행(`workflow_dispatch`)이다. push 자동 실행은 아직 없다. 기존 서버가 `~/meetudy`에서 `compose.server.yml`, `compose.app.yml`, `.env.db-admin`, `.env.app`, `.env.migration`으로 실행되고 있어야 한다. MySQL 서비스명은 `mysql`, 백엔드는 `app`, Compose 프로젝트명은 기존 기본값 `meetudy`를 유지한다. 기존 DB 볼륨을 재생성하지 않는다.

### 장소 데이터 운영 방식 확정 (2026-09-17)

사용자가 선택한 첫 번째 방식: AWS에서 관리자가 승인·수정한 장소 정보를 최종 기준으로 삼고, 로컬 DB는 개발·실험용으로 사용한다.

- 실제 서비스에 반영할 장소 수정은 AWS의 관리자 승인·수정 흐름에서 확정한다. 로컬에서 시험한 변경은 자동으로 AWS에 전달하지 않는다.
- 로컬과 AWS 사이의 DB 자동 동기화는 하지 않는다. 로컬 전체 덤프로 AWS DB를 덮어쓰지 않는다.
- 스키마 변경은 새 Flyway 마이그레이션으로 전달한다. 장소 데이터를 변경하는 SQL은 AWS의 승인·수정 결과와 충돌하는지 먼저 검토한다. 배포 성공이 로컬 데이터의 동기화를 뜻하지 않는다.
- 대량 장소 추가·갱신 도구는 실제 필요가 생기면 별도로 설계한다. 그때 장소 식별 방법과 기존 검수 정보 보존 규칙을 정한다.

이 절은 운영 정책의 합의다. AWS에서 관리자 로그인·승인·수정까지 실제로 검증했다는 의미는 아니며, 해당 연동 검증은 별도로 진행한다.

## 핵심 파일 두 개

- `.github/workflows/deploy-test.yml`: Java 25로 테스트·JAR 생성 → SSH로 릴리스 전송 → 서버 스크립트 실행.
- `deploy/deploy-test.sh`: 체크섬·필수 파일 확인 → 새 이미지 빌드 → 백엔드 정지 → 서버 DB 백업 → Flyway 적용 및 검증 → 새 이미지 실행 → 추천 API의 성공·후보 5개 확인.

기존 `deploy/compose.migration.yml`을 재사용한다. 마이그레이션 진입점은 기존 `MigrationMain`, 서버 런타임 계정과 별도의 비밀파일을 사용한다. 루트·마이그레이션 비밀번호를 API 컨테이너에 전달하지 않는다.

2GB 서버에서 마이그레이션과 백엔드 메모리가 겹치지 않도록 백엔드를 잠시 정지한다. 따라서 무중단 배포가 아니며 백업·마이그레이션·부팅 동안 API 접속이 중단된다. MySQL은 계속 실행한다.

## 서버 최초 준비

1. Lightsail 고정 IP를 연결하고 SSH로 정상 접속하는지 확인한다. IP를 바꿨다면 아래 GitHub 값도 변경한다.
2. Ubuntu에서 `sudo -n docker info >/dev/null`이 성공해야 한다. 워크플로는 비대화형이므로 sudo 비밀번호를 입력할 수 없다.
3. `command -v bash flock gzip curl python3 sha256sum`으로 도구를 확인한다.
4. 기존 SSH 개인키를 채팅이나 저장소에 올리지 않는다. GitHub 배포용 SSH 키를 별도로 생성해 서버의 `~/.ssh/authorized_keys`에 공개키만 등록한다. 사용자 확인 기준으로 배포용 키 등록과 직접 접속 시험은 완료했다.
5. 서버 방화벽의 SSH 규칙은 Actions 실행기에서도 접근 가능해야 한다. 개인 PC IP만 허용했다면 연결되지 않는다. 현재 규칙을 확인한 뒤 실행기 접근 방식을 정한다. self-hosted runner를 이 2GB 앱 서버에 설치해서 빌드를 함께 돌리지 않는다.

서버에서 호스트 공개키를 확인하는 명령(개인키 아님):

```bash
sudo cat /etc/ssh/ssh_host_ed25519_key.pub
```

확인한 키로 `고정IP ssh-ed25519 공개키본문` 형식의 known_hosts 한 줄을 만든다. 브라우저 로그인의 실패와 무관하며 현재 인증된 SSH 세션에서 확인한다. 워크플로에서 임의로 `ssh-keyscan` 결과를 신뢰하거나 호스트 확인을 끄지 않는다.

## GitHub 설정

저장소: `meetudy/backend`. Settings → Environments → `test` 환경을 만들고 아래 Environment secrets를 등록한다.

| 이름 | 값 |
|---|---|
| `DEPLOY_HOST` | 현재 Lightsail 고정 IPv4 또는 검증된 호스트명 |
| `DEPLOY_USER` | `ubuntu` |
| `DEPLOY_SSH_KEY` | 서버에 공개키를 등록한 배포용 개인키 전체 |
| `DEPLOY_KNOWN_HOSTS` | 위에서 직접 확인한 `호스트 ssh-ed25519 공개키` 한 줄 |

DB 비밀번호·Kakao/SBIZ 키는 이미 서버의 `.env.*`에 있으므로 Actions에 중복 등록하지 않는다. 개인키는 GitHub의 secret 입력란에서만 처리하고 채팅으로 전달하지 않는다. SSH 권한을 가진 계정으로 배포하므로 GitHub 저장소 및 `main` 변경 권한도 제한해야 한다.

파일이 기본 브랜치 `main`에 반영돼야 Actions 탭의 수동 실행 버튼을 사용할 수 있다. Actions → Deploy test server → Run workflow → main. 다른 브랜치는 실행을 건너뛴다. [GitHub 수동 실행 문서](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow).

서버를 직접 변경할 수 있는 Actions 실행은 개인키·네트워크·호스트 검증을 준비한 뒤 진행한다. 2026-09-17 사용자 확인 기준으로 `test` 환경의 `main` 제한과 secrets 4개 등록을 완료했고, SSH 인증 문제 해결 후 재실행한 Actions가 초록색 성공으로 종료됐다. 이 기록은 사용자의 실행 결과 보고에 근거하며 원격 로그를 별도로 조회한 검증은 아니다.

## 배포 후 서버 파일

- `~/meetudy/releases/<커밋>-<실행번호>-<시도번호>/`: JAR, 실행 코드, 체크섬, 배포 설정.
- `~/meetudy/backups/<릴리스>.sql.gz`: 변경 전 AWS DB 백업. 파일은 비공개 권한으로 생성하며 개발 DB를 가져온 것이 아니다.
- `~/meetudy/current-release`: API 확인까지 성공한 릴리스 식별자.

릴리스마다 새 이미지 태그를 사용한다. 수동 운영 명령에는 현재 릴리스 override를 포함해야 한다. 기존 두 Compose 파일만으로 `up`하면 옛 `meetudy-backend:local` 이미지를 선택할 수 있다.

이 override는 migration 서비스의 경로도 포함하므로 일반 운영 명령에서도 `compose.migration.yml`을 함께 포함한다.

```bash
cd ~/meetudy
release=$(cat current-release)
sudo docker compose --project-name meetudy --project-directory "$PWD" \
  --env-file .env.db-admin -f compose.server.yml -f compose.app.yml \
  -f "releases/$release/compose.migration.yml" \
  -f "releases/$release/release.yml" logs --tail=80 app
```

DB 백업은 같은 서버 디스크에만 남기므로 디스크 장애 대비 외부 백업을 대신하지 못한다. 자동 삭제는 넣지 않았다. 이미지·릴리스·백업이 쌓이는 디스크 사용량과 보관기간은 후속으로 정한다.

## 실패와 DB 변경의 한계

- 테스트 실패: 서버에 전송하지 않는다.
- 이미지 빌드·사전 점검 실패: 기존 백엔드를 정지하지 않는다.
- 백업 실패: 마이그레이션과 새 백엔드를 실행하지 않는다. 기존 앱은 정지된 상태이므로 원인을 확인하고 복구한다.
- Flyway 실패: 새 백엔드를 실행하지 않는다. MySQL DDL은 일부 적용됐을 수 있으므로 로그·현재 스키마부터 확인한다. `repair`나 DB 복원을 자동 실행하지 않는다.
- 새 API 확인 실패: 새 앱을 정지하고 실패 처리한다. 백업과 이전 이미지가 남지만 DB를 자동으로 되돌리지 않는다.
- workflow 동시 실행을 직렬화하고 서버의 `flock`으로 중복 실행도 막는다. Actions에서 실행을 강제로 취소하면 서버 상태를 확인해야 한다.

컬럼 삭제·이름 변경이나 신규 테이블 권한 변경은 SQL만 추가한다고 해결되는 것이 아니다. 이전/새 코드 호환성과 앱 계정의 필요한 권한을 함께 검토한다. 앱 계정은 테이블별 권한이므로 새 테이블의 쓰기 권한은 관리자가 별도로 부여해야 한다.

## 이번 로컬 검증

- Gradle `test bootJar migrationClasses` 성공: 190개 중 189개 통과, 1개 건너뜀. 로컬의 Git 제외 실험 테스트도 포함하므로 GitHub의 테스트 수와 다를 수 있다.
- actionlint 1.7.7로 워크플로 문법·표현식 검사 통과(shellcheck/pyflakes 검사는 제외).
- 네트워크 없는 컨테이너에서 Docker·curl을 가짜 명령으로 대체한 흐름 시험: 성공, 백업 실패, Flyway 실패, API 확인 실패 4개 통과.
- 이 시험은 새 배포 스크립트의 제어 흐름 검사이며 실제 SSH 전송·실제 DB 백업 복원·GitHub Actions 실행의 성공을 보장하지 않는다. 기존 컨테이너 통합 시험은 deployment-rehearsal-2026-09-17.md 참조.
- 후속 실제 실행: 사용자 보고 기준 GitHub Actions 배포 성공. 로컬 시험과 실제 실행의 확인 근거를 구분하며, 관리자 API 연동과 외부 HTTPS 접속 검증은 별도다.

## 2026-09-18 외부 HTTPS 연결 확인

이 절의 최신 실행 상태는 위 준비 당시 기록보다 우선한다. 확인 근거는 사용자가 전달한 콘솔 화면과 실제 명령 출력이며, 원격 서버 설정 전체를 별도로 감사한 것은 아니다.

- API 기본 주소: `https://api.djustamp.com`.
- Lightsail 고정 IPv4: `43.202.206.209` (기존 임시 IP `43.201.83.208` 대체). 사용자가 GitHub `DEPLOY_HOST` 및 `DEPLOY_KNOWN_HOSTS` 수정 완료를 보고했다. IP 변경 후 Actions 재실행은 미확인.
- DNS: Lightsail의 `djustamp.com` 영역에 `api` A 레코드 설정. 등록 도메인의 네임서버를 해당 영역의 4개 값으로 변경했다. 도메인 만료일은 2026-12-25이며 자동 갱신은 비활성으로 표시됐다.
- Ubuntu Nginx 1.24.0이 외부 요청을 `127.0.0.1:8080`으로 전달한다. 안내한 설정은 업로드 허용 크기 30m, Host 및 전달 헤더, 응답 대기 60초다.
- Certbot 2.9.0으로 인증서 발급 및 Nginx 적용 성공. 초기 인증서 만료일 2026-12-17, 출력상 자동 갱신 작업 등록 완료. `certbot renew --dry-run` 결과는 아직 받지 않았다.
- 외부 Windows에서 `--resolve`로 IP를 지정한 HTTPS 추천 요청 HTTP 200을 확인했다. DNS 조회 실패가 이어졌으나 Windows DNS 캐시 비우기 후 시스템 조회에서 새 IP가 반환됐다. 이어서 **우회 옵션 없는 일반 HTTPS 요청도 HTTP 200, success=true, 후보 5개**로 성공했다. 모든 재귀 DNS 서버의 반영 완료를 뜻하지는 않는다.
- 팀원에게 기본 주소 전달 가능. 웹 연동 시 실제 프론트 origin에 맞춘 CORS 확인은 별도이며, HTTPS 관리자 사용 전 Secure 쿠키·프록시 전달 설정 확인도 남아 있다.

### 관리자 확인과 남은 테스트 데이터

사용자가 AWS에 별도의 ACTIVE/SUPER_ADMIN 계정을 생성하고 로그인·권한 조회·제보 목록(39건)·39번 상세 조회·로그아웃 성공을 확인했다. 비밀번호와 해시는 기록하지 않는다. 실제 승인·수정 검증은 사용자의 요청으로 중단했다.

- 테스트 전 개수: curated_place 39, place_identity 39, curated_place_station 86, place_submission 39.
- 서버 백업: `~/meetudy/backups/before-admin-test-fpyV778J.sql.gz`, 사용자 출력상 43KB, gzip 검사 및 Dump completed 확인. 복원 시험은 미실행.
- 테스트 제보 **40번**은 HTTP 201/PENDING으로 생성됐으며 아직 정리하지 않았다. 테스트 식별자는 `99951311198240017353751589122024`. 승인하지 않았고, 향후 정리 시 ID·식별자·상태를 확인해 해당 테스트 제보와 종속 데이터만 대상으로 한다. 서버 전체 DB를 복원하지 않는다.

## 학습 포인트

- CI는 코드 테스트·빌드, 배포 작업은 검증한 결과물을 서버에서 실행하는 과정이다.
- Flyway가 적용 완료한 버전을 기억하므로 같은 파일을 매번 전달해도 이미 적용된 SQL을 다시 실행하지 않는다.
- 앱 이미지의 롤백과 DB 변경의 롤백은 별개다. 그래서 실패했다고 이전 앱을 무조건 켜거나 DB를 덮어쓰지 않는다.

우선 읽을 코드는 워크플로의 `workflow_dispatch`·`concurrency`와 서버 스크립트의 `phase`·실패 처리다. 왜 배포 순서가 필요한지 설명할 수 있으면 이 구성의 핵심을 이해한 것이다.
