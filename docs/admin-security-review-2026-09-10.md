# 관리자 인증·인가 점검 — 2026-09-23 현행

저장소 AdminSecurityConfig/AdminAccessPolicy/AdminLoginAttempts 및 승인·사진 공개 조건을 대조했다. 관련 자동 테스트35개 통과 기록은 기존 검증이며 이번 문서 작업에서 재실행한 결과가 아니다. 검토 범위에서 인증 우회는 찾지 못했지만 전체 침투 테스트·의존성 CVE·AWS 브라우저 종단 검증 완료를 뜻하지 않는다.

## 현재 정책

- BCrypt 비밀번호·서버 메모리 세션, 쿠키 HttpOnly/SameSite=Lax, 기본 만료30분. Secure는 ADMIN_SESSION_COOKIE_SECURE 설정이며 AWS 실제 쿠키 검증은 남아 있다.
- 로그인·로그아웃을 포함한 관리자 POST는 CSRF 검사. 공개 csrf GET으로 토큰을 받고 같은 세션 쿠키를 유지한다.
- 보호 요청마다 DB 활성 상태·현재 역할을 검사한다. 미등록 경로/메서드는 기본 차단한다. UI에서 버튼을 숨기는 것으로 권한 검사를 대체하지 않는다.
- REVIEWER/OPERATOR/SUPER_ADMIN 모두 제보 목록·상세·사진·승인/반려 가능. 이 컨트롤러들은 구현됐다. PENDING 처리·심사자 기록·장소 반영을 트랜잭션으로 묶고 승인/반려 경합을 잠금으로 제어한다.
- operations는 OPERATOR 이상, accounts는 SUPER_ADMIN으로 권한을 예약했지만 실제 API는 없다. facility-reports도 예약 경로일 뿐 구현된 별도 API가 아니다.
- 계정별5회 실패/15분 잠금·429 구현. Nginx 로그인 POST의 IP별/전체 제한은 별도 계층이다. IP 허용목록이 아니므로 관리자 이동 시 허용 IP를 갱신하지 않는다.
- 사진 공개는 APPROVED 제보+ACTIVE 자체 장소 조건이다. 일반 방 참가자는 소유권 인증 없이 코드 공유 접근을 허용하는 기존 계약이다.

## 서버 확인과 남은 점검

AWS 앱은 사용자 출력상127.0.0.1:8080, Nginx HTTPS 경유다. 로그인·제보 POST의429와 해당zone 로그를 확인했다. [제한 수치·검증](security-rate-limits-2026-09-23.md). 런타임과 마이그레이션 계정을 분리한 배포 구성을 사용하며 예전 local 계정의 ALL PRIVILEGES 기록을 현재 AWS 권한으로 단정하지 않는다. AWS V21·별점 실제 쓰기 확인은 [현황](current-system-status.md)을 따른다.

9/18에는 AWS 별도 ACTIVE/SUPER_ADMIN 계정 생성과 로그인·me·제보 목록/상세·로그아웃 성공을 사용자가 확인했다. [당시 배포 기록](manual-deployment-2026-09-17.md). 실제 승인·수정은 중단했으며 이 기록을 Secure 쿠키·프론트 브라우저 종단 검증으로 확대하지 않는다.

남은 항목은 로그인 전역 synchronized/실패 기록 포화 처리, 실제 Secure 쿠키·프록시·프론트 세션/CSRF, 계정 잠금 유발 DoS, 저장 공간·공개 API 요청 제한, 전체 감사 정책·계정 관리 민감 작업, 라이브러리 및 Git 비밀값 이력 점검이다. 운영 관리자6명 발급 완료나 실제 전체 권한 시험을 수행한 것으로 기록하지 않는다.

현재 모든 검수자가 같은 제보를 보는 역할 기반 권한 구조다. 관리자별 행 소유/조직 경계는 없으며 RLS 도입은 합의하지 않았다. 아래 RLS 비교와 당시 검증 기록은 역사적 판단 근거로 보존한다.

<details>
<summary>이전 설계·구현·검증 기록 (당시 상태, 현재 계약 아님)</summary>

아래 원문은 변경 경위를 보존한 이력이다. 미구현·다음 작업·현재라는 표현과 테스트 수치는 각각 기록 당시 기준이며 위 현행 계약보다 우선하지 않는다.

# 관리자 역할 및 보안 재검토 — 2026-09-10

범위: 현재 저장소의 모든 Controller/보안 필터, 관리자 엔티티, 세션·CSRF·CORS,
로컬 MySQL 권한/포트. 외부 배포 환경 침투 테스트나 전체 의존성 취약점 스캔은 아니다.

## 변경

- V10 admin.role VARCHAR(20) NOT NULL DEFAULT REVIEWER, CHECK 세 역할 제한. 기존 DISABLED 유지.
- 역할은 STRING enum 저장. 공개 요청으로 역할을 받는 계정 API는 아직 없다.
- 로그인 세션의 과거 역할을 믿지 않고 보호 요청마다 DB의 활성 상태와 현재 역할을 조회한다.
- 관리자·일반 경로 모두 메서드/경로 허용 목록, 나머지 기본 차단. 새 API는 보안 정책에도 등록해야 한다.
- 운영 조회는 GET만, 알 수 없는 서버 실행/삭제/실험 경로는 최고 관리자에게도 차단.
- SQL 바인딩 TRACE OFF: 관리자 해시·방 hostToken 등 민감값이 로그에 노출될 수 있었음.
- Docker DB 포트 127.0.0.1:3307로 제한하고 실제 컨테이너 반영. 볼륨 유지.

## 역할별 API 정책

사용자 확정: 백엔드(본인)는 SUPER_ADMIN, 프론트는 OPERATOR, 디자이너는 REVIEWER로 운영한다.
모든 등급이 장소 제안과 시설 제보를 승인·반려할 수 있다. 등급은 승인 결재 단계가 아니라
향후 오류 대응을 위한 운영 기능 및 관리자 계정 관리의 접근 범위를 구분한다.
OPERATOR의 구체적인 오류 대응 기능은 추후 정의하며, 등급만으로 코드 실행·배포·DB 직접 접근을 허용하지 않는다.
같은 제안은 승인 또는 반려 중 한 번만 최종 처리한다. 승인 후 반려나 반려 후 승인은 현재 흐름에 포함하지 않는다.
현재 AdminAccessPolicy는 세 역할 모두 approve/reject 경로를 허용하므로 이 합의를 위해 권한 코드를 변경할 필요는 없다.

| 기능 | REVIEWER | OPERATOR | SUPER_ADMIN | 구현 상태 |
|---|---|---|---|---|
| GET auth/me | 허용 | 허용 | 허용 | 구현 |
| GET place-submissions, facility-reports 목록/숫자ID 상세 | 허용 | 허용 | 허용 | 경로 예약, 미구현 |
| POST 위 제안의 숫자ID/approve 또는 reject | 허용 | 허용 | 허용 | 경로 예약, 미구현 |
| GET operations/status, operations/logs | 차단 | 허용 | 허용 | 경로 예약, 미구현 |
| GET/POST accounts, PATCH accounts/숫자ID/role 또는 status | 차단 | 차단 | 허용 | 경로 예약, 미구현 |
| 그 밖의 기능/메서드 | 차단 | 차단 | 차단 | 기본 차단 |

로그인 POST/CSRF GET는 익명 접근 가능. 로그인·로그아웃 POST도 CSRF 검사.
로그아웃은 보안 필터가 세션을 폐기한다. 허용 판정이 미구현 API를 생성하지는 않는다.
me 응답에 role 추가. UI 메뉴 숨김만으로 권한을 보장하지 않는다.

## RLS 판단

2026-09-10 재검토: 관리자 최대 약 6명, 권한 있는 한 명의 승인으로 최종 처리한다는 사용자 결정 반영.
관리자 수와 결재 인원은 RLS 도입 기준이 아니다. 서로에게 숨겨야 할 행이 있는지가 기준이다.
ERD(Mermaid), DBML, Chen의 관리자 속성과 V10/JPA에 role이 모두 존재함을 대조했다.
ERD의 CHECK 요약 표에 누락된 admin.role을 보완했다. 이번 검토에서는 실제 DB를 재조회하지 않았다.

- MVP 추천: 현재 세션 인증과 서버 RBAC를 유지한다. RLS용 속성이나 별도 정책 테이블은 추가하지 않는다.
- 승인 구현 요구: 권한 재검증과 PENDING 상태 확인, 장소 반영, 최종 심사자 기록을 하나의 트랜잭션으로 처리한다.
  같은 제안에 대한 승인/승인 또는 승인/반려 경합에서는 한 번만 최종 처리되도록 보장한다. 아직 미구현이다.
- 비교: 앱 객체 단위 접근 검사는 지역·조직별 담당 범위가 생길 때 도입한다. DB RLS는 그 경계를 DB에서도
  강제해야 할 때 검토하며, 현재 MySQL에서 이를 위해 DB를 교체하는 비용은 현재 요구에 비해 크다.

현재 요구는 업무별 기능 권한(RBAC)이다. 검수 담당자 전원이 같은 제안 목록을 보는 구조이며,
관리자별 소유 행/지역/조직 경계는 아직 없다. 따라서 현재 RLS를 추가할 필요는 없다.
이것은 RBAC가 모든 공격을 막는다는 뜻이 아니다.

MySQL 8.0 기본 권한은 글로벌/DB/테이블/컬럼/루틴 등의 범위이며 PostgreSQL식 CREATE POLICY RLS와 다르다.
앱은 공유 DB 계정으로 접속하므로 DB는 HTTP 세션의 REVIEWER/OPERATOR를 자동으로 알지 못한다.
admin.role은 MySQL 접속 계정 권한과 별개다. SQL 직접 접근/주입/서버 장악은 앱 역할 검사를 우회할 수 있다.

추후 고객사/조직/지역/제출자별 비공개 행을 나누면 객체 단위 권한 검사를 조회·수정 모두에 적용해야 한다.
그때 DB 격리(뷰/저장 루틴/분리 계정 또는 native RLS 지원 DB)를 방어 계층으로 검토한다.
방 code는 기존 합의된 공유 접근 수단이고, 관리자 role 추가로 방별 접근 정책이 해결되는 것은 아니다.

## 배포 전 남은 보안 작업

1. 로그인 계정별 5회 실패/15분 잠금/429 구현(후속 보완). IP 요청량 제한과 공개 검색·제안·모임 생성의 요청량 제한은 미구현. 다중 서버 공유와 잠금 유발 DoS 대응도 필요.
2. 현재 실제 midpoint DB 계정은 midpoint.* ALL PRIVILEGES. Flyway와 런타임 계정을 분리하고 런타임은 필요한 DML만 허용해야 한다.
   이번에는 자격증명/계정 생성 정책을 임의로 변경하거나 권한을 회수해 마이그레이션을 깨지 않았다.
3. 배포에서 HTTPS 및 ADMIN_SESSION_COOKIE_SECURE=true 필수. 현재 local은 HTTP 개발용이다.
4. 감사 로그/보관·열람 정책 미구현. 향후 승인·계정 변경에 행위자/대상/성공 여부 기록, 비밀값 마스킹 필요.
   운영자에게 raw 로그·환경변수·SQL 콘솔을 제공하지 않는다.
5. 최고 관리자 발급/마지막 최고 관리자 비활성화 방지/민감 작업 재인증은 계정 관리 API 구현 시 필요.
6. 역할 검사와 향후 쓰기 사이 동시 변경까지 막으려면 승인/계정 변경 서비스 트랜잭션 안에서도 권한을 재검증해야 한다.
7. 기존 로그인 당시 UserDetails에는 BCrypt 해시가 포함되지만 인증 후 Spring 기본 credentials erasure를 사용한다.
   세션 쿠키·CSRF 토큰·비밀번호는 로그나 응답 디버그 자료에 남기지 않는다.

## 검증

- 실제 V10 성공, 기존 계정 id1 DISABLED/REVIEWER 유지, JPA 매핑 부팅 확인.
- DB 포트 실제 127.0.0.1:3307 확인.
- 역할 행렬과 메서드 위조/미등록 경로 차단, 동일 세션의 역할 상승·하향/비활성 전환 테스트.
- 실제 운영 관리자 계정을 생성하지 않았으므로 실계정별 로그인은 mock Repository 필터 테스트 범위다.

## 근거

- [OWASP Authorization](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html): 최소 권한, 기본 차단, 매 요청 검사.
- [MySQL 8.0 Privileges](https://dev.mysql.com/doc/refman/8.0/en/privileges-provided.html): DB 권한 범위.
- [PostgreSQL Row Security Policies](https://www.postgresql.org/docs/current/ddl-rowsecurity.html): 행별 조회·변경 정책과 기본 거부 동작. MySQL에 그대로 적용하는 문법이 아니다.
- [OWASP SQL Injection Prevention](https://cheatsheetseries.owasp.org/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.html): DB 계정 최소 권한.
- [OWASP REST Security](https://cheatsheetseries.owasp.org/cheatsheets/REST_Security_Cheat_Sheet.html): 요청량 제한과 리소스 남용.

</details>
