# 공공데이터 자동 조회 — 저장 구조 첫 단위

상태: V11 SQL 및 엔티티 작성. 실제 DB 적용·접수 연결·API 호출·작업 실행은 아직 하지 않았다.
후속: PublicDataPlaceClient 작성 및 네트워크 없는 테스트 통과. 검증된 시군구별 카페 조회를
페이지 단위로 제공한다. 실제 Java 클라이언트의 외부 호출과 접수 후 자동 실행은 아직 검증/연결하지 않았다.
기존 V10 ERD/DBML/Chen은 적용된 모델이며, 아래는 V11 추가 모델이다.

사용자 합의: 별도 보조 테이블로 제안 원본과 자동 조회를 분리한다. 접수 후 바로 조회하며
사용자에게 외부 조회 대기를 요구하지 않는다. 관리자 승인 구현보다 이 흐름을 우선한다.

```mermaid
erDiagram
    place_submission ||--o| place_submission_lookup : "자동 조회"
    place_submission_lookup {
        bigint submission_id PK,FK
        varchar lookup_status
        varchar public_place_id
        varchar matched_name
        varchar matched_road_address
        decimal latitude
        decimal longitude
        char data_reference_month
        datetime created_at
        datetime updated_at
    }
```

- submission_id는 PK 겸 FK다. 한 제안에 최대 한 기록이며 원본 삭제 시 보조 기록도 삭제한다.
- WAITING → PROCESSING → MATCHED / NEEDS_REVIEW / FAILED.
- MATCHED는 명확한 단일 후보이며 승인·현재 영업·시설 확인을 뜻하지 않는다.
- NEEDS_REVIEW는 검색 재료 부족·미일치·복수 후보다. 첫 단위에서는 복수 후보 목록을 저장하지 않는다.
- FAILED는 외부 조회 오류다. 원문 응답·예외 메시지·인증 URL은 저장하지 않는다.
- MATCHED에만 공공데이터 업소번호·상호·주소·좌표·기준월을 함께 보관한다.
  사용자 제안 원본과 Kakao 검색 응답은 이 테이블에 복제하지 않는다.
- created_at/updated_at과 상태 인덱스는 후속 작업의 대기 조회·장기 처리 감지에 사용한다.

## 다음 단위에서 해결할 것

1. 현재 접수에는 카카오 ID·링크·시설만 있다. 공공데이터 검색 재료 전달 방식과 이용 범위를 확인한다.
   검색어 전달 없이 자동 매칭이 가능한 것처럼 구현하지 않는다.
2. 접수와 WAITING 기록을 같은 트랜잭션으로 저장하고, 커밋 후 작업을 실행한다.
3. 외부 통신 동안 DB 트랜잭션을 열어두지 않는다. 작업 선점·시간 제한·실패 시 관리자 노출을 구현한다.
4. 재시작 뒤 WAITING/오래된 PROCESSING 복구, 중복 실행 방지와 재시도 시 이전 결과 제거를 설계한다.
   현재 엔티티에는 재시도 기능이 없으며 실행 이력을 쌓는 구조도 아니다.
5. 기존 39개 승인 제안은 자동 조회에 소급 등록하지 않는다. 관리자 목록·승인 연결은 이후 단계다.
6. V11 실제 적용과 JPA validate, 기존 ERD/DBML/Chen 동기화는 다음 검증 단계다.

## 검색 화면과 데이터 연결 재검토

**추가 확인으로 일부 정정:** 아래는 최초 검토 기록이다. 이후 공공데이터와 요청 내 메모리 비교를
허용한 카카오 Map 답변을 확인했다. [최신 정책 검토](kakao-public-data-policy-review-2026-09-10.md)를 우선한다.
외부 API로의 카카오 값 전송과 응답 후 비동기 보관은 해당 허용 답변의 확인 범위 밖이다.

- 현재 GET /api/place-submissions/search는 상호·도로명주소·지번주소를 반환한다.
  사용자는 상호 아래 주소를 보고 장소를 선택하는 화면을 원한다. 이 표시는 프론트에서 구현할 수 있다.
- 선택한 Kakao 응답의 상호·주소를 공공데이터 검색으로 전송하는 방식은 아직 확정하지 않았다.
- 2026-09-10 확인한 [카카오 운영정책 제5조 30항](https://developers.kakao.com/terms/ko/site-policies)은
  받은 정보의 검색 엔진/디렉터리 입력 등 이용을 제한한다. 비저장만으로 교차 서비스 검색 이용이 허용된다고
  단정하지 않는다. 사용자 선택 또한 별도의 이용 허락으로 해석하지 않는다.
- 사용자 직접 입력 검색어 전달을 대안으로 제시했지만 아직 선택되지 않았다.
  따라서 등록 DTO에 검색어/주소를 추가하거나 데이터 전송을 활성화하지 않았다.
- 독립적으로 공공데이터 클라이언트만 구현: 페이지당 1000건, 10초 제한, 자동 반복/재시도 없음,
  키 단일 인코딩, 외부 오류를 빈 결과와 구분, 인증 URL이 포함된 예외 cause 미전파.
  이 시군구 조회를 이름 검색 API로 오인하지 않는다. 검색어 → 검색 범위 결정 및 후보 매칭은 후속 설계다.
