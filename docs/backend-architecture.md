# Meetudy 백엔드 아키텍처

2026-09-23, main `e7ac664` 기준 구현 구조다. 서버 확인 범위는 [현재 시스템 상태](current-system-status.md)를 따른다. Caffeine 캐시와 목록 placeId 보완은 구현·push 완료이며 이번 AWS 배포 결과는 아직 확인하지 않았다.

이후 로컬 V22는 알림 완료 기록을 제보 행으로 통합했고 V23은 미사용3개·파생 역 연결1개를 제거했다. 그림의 앱·DB·큐 구성은 같으며 최신 테이블 관계는 [ERD](erd.md), 변경 근거는 [알림 단순화](notification-simplification-2026-09-23.md)를 따른다.

![Meetudy 백엔드 아키텍처](images/backend-architecture.png)

[벡터 원본 SVG](images/backend-architecture.svg) · [공유용 PNG](images/backend-architecture.png)

## 그림 읽는 순서

1. 사용자·관리자 화면의 HTTPS 요청을 Lightsail 호스트의 Nginx가 받는다. TLS 종료와 로그인·제보 POST 요청량 제한을 적용하고 루프백에 바인딩된 앱8080으로 전달한다.
2. 하나의 Spring Boot 앱에서 Spring Security와 Spring MVC를 사용한다. 관리자 인증은 세션·CSRF·BCrypt이고, 일반 사용자 회원 로그인은 없다. 업무 서비스는 JPA/Hibernate 및 JdbcTemplate으로 MySQL을 조회·변경한다.
3. 지하철 원천은 DB에 있지만 부팅 시 순수 Java 엔진의 APSP 계산표를 만든다. 요청 중 이동시간 계산은 메모리 표를 사용한다. Caffeine도 같은 앱 메모리에 있으며 주변 검색 성공 결과만 완료 후1분·최대256개 영역으로 공유한다.
4. WebClient로 카카오 검색·도보와 공공 상가정보를 호출한다. 캐시 미스 시 주변 검색을 로딩하며 키워드/사각형 검색·공공 비교·도보 응답 자체는 이 캐시 대상이 아니다. WebClient를 쓴다고 서버 전체가 WebFlux 구조인 것은 아니다.
5. 정기 제보 알림은 Spring Scheduling, MySQL 작업/완료 기록, RabbitMQ 발행·소비, Slack Webhook으로 이어진다. 실패 메시지는 DLQ에 격리한다. 별도 ERROR 알림은 Logback의 비동기 작업과 Java HttpClient를 사용하며 RabbitMQ를 거치지 않는다.
6. 수동 GitHub Actions는 Java25/Gradle로 테스트와 JAR를 만든 뒤 SSH/SCP로 서버에 전송한다. 서버에서 Docker 이미지 빌드, 별도 Flyway 컨테이너 실행, 앱 교체와 추천 API 확인을 수행한다. 앱 시작 시에는 JPA validate를 사용한다.

## 표기 범위

- 앱·MySQL·RabbitMQ는 컨테이너이며 Nginx는 호스트 설정이다. Flyway 컨테이너는 배포 중 실행하는 별도 작업이다.
- 사진은 MySQL MEDIUMBLOB에 저장한다. 메모리 계산표·캐시·세션과 영구 DB 저장을 구분한다.
- 화살표는 주요 흐름이며 모든 메서드 호출·DB 접근·응답 반환을 열거하지 않는다. 알림 작업과 완료 기록도 MySQL에 저장한다.
- 정기 알림의 첫20시 생성→소비→완료 기록 전체 검증과 실행 중 API JVM의 실제 오류 알림 검증은 남아 있다. 프론트 전체 연동 완료를 나타내는 그림이 아니다.

## 코드 근거

- [의존성과 테스트](../build.gradle), [Docker 런타임](../Dockerfile)
- [수동 배포 워크플로](../.github/workflows/deploy-test.yml), [서버 배포 스크립트](../deploy/deploy-test.sh), [마이그레이션 컨테이너](../deploy/compose.migration.yml)
- [보안 설정 확인 기록](security-rate-limits-2026-09-23.md), [검색 캐시](kakao-nearby-cache-2026-09-23.md)
- [정기 알림 계약](notification-current-contract.md), [ERROR 알림](error-log-slack-2026-09-23.md), [지하철·도메인](domain.md)
