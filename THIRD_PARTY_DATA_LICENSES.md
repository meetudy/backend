> **2026-09-23 상태 구분:** 이 문서의 커밋·라이선스·정규화 수치는 초기 시드의 출처 기록이다. V6 PENDING은 이후 V7 승인으로 전환됐으며 현재 AWS 행 수를 나타내지 않는다. 역 주변 검색의 최신 단기 캐시 경계는 [1분 캐시 계약](docs/kakao-nearby-cache-2026-09-23.md)을 따른다. 이번 점검은 원출처의 라이선스를 새로 법률 검토한 것이 아니다.

> **현재 적재 상태:** V7로 초기 39곳 승인 완료. V8은 소상공인시장진흥공단 공공데이터의 상호·주소 일치 7곳 좌표만 보완했다.
> 공공데이터 기준월 202606, 조회일 2026-09-08. [출처·업소번호·변환 및 비교 근거](docs/sbiz-coordinate-review-2026-09-08.md).
> 좌표는 기존 DECIMAL(10,7)에 맞춰 반올림했으며 원본 시설·제출값·관찰일은 변경하지 않았다.
> [공식 공공데이터 안내](https://www.data.go.kr/data/15012005/openapi.do)의 이용허락범위 제한 없음 확인에 근거한다.
> 카카오 사용자 제안은 ID·링크와 사용자 시설만 저장하며 검색 이름·주소·좌표는 저장하지 않는다.
# 제3자 장소 데이터 출처와 라이선스

카카오/공공데이터 일시적 비교의 최신 판단: [2026-09-10 추가 정책 검토](docs/kakao-public-data-policy-review-2026-09-10.md).
요청 내 메모리 비교 후 폐기에 대한 허용 답변과 외부 검색 전송·비동기 보관의 미확인 범위를 구분한다.

*갱신일: 2026-09-10. 아래 GitHub 정규화 기록은 2026-08-31 기준.*

이 문서는 초기 장소 시드에 사용하는 데이터셋의 라이선스와 변환 범위를 기록한다. 장소 행마다
저장소명·라이선스·커밋 컬럼을 반복하지 않고, `facility_report.evidence_reference`에 커밋 고정 원본 URL을
남긴다. 실제 시드 파일을 갱신하면 이 문서의 커밋과 변환 내역도 함께 갱신한다.

정규화 결과는 `src/test/resources/place/github-cafe-seed-normalized.tsv`에 있다. 두 출처의 원본 45행을
삭제 없이 보존하되, 폐업 확인 6행은 `HIDDEN`, 나머지 39행은 `REVIEW_REQUIRED`로 구분했다. 39행은
Flyway V6에서 `place_submission(PENDING)`으로 적재하며, 관리자 승인 전이므로 아직 추천에 노출되는
`curated_place`는 아니다.

## utilForever/awesome-cafe

- 원본: <https://github.com/utilForever/awesome-cafe>
- 사용 기준 커밋: `075df34db347ba2a2c836171d37f4bc8feb6f48d`
- 라이선스: MIT License
- 저작권 표시: Copyright (c) 2022 Chris Ohk
- 사용 범위: 서울·경기·인천의 일반 카페 후보와 저장소 작성자가 직접 구조화한 시설 설명
- 제외: 폐업 확인 장소는 추천 후보에서만 제외하고 정규화 파일에는 `HIDDEN` 이력으로 보존. 외부 링크
  목적지의 리뷰·이미지·지도 콘텐츠는 수집하지 않음
- 변경 표시: 원본 설명을 서비스 enum으로 변환하고, 모든 값은 `facility_report(PENDING)`으로 적재한다.

라이선스 원문(사용 커밋 고정): <https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/LICENSE>

## pqvst/cafeandcowork

- 원본: <https://github.com/pqvst/cafeandcowork>
- 사용 기준 커밋: `7d450c454d63e891acf0be0f543c44c2bfab5aa3`
- 라이선스: Creative Commons Attribution-ShareAlike 4.0 International
- 저작권 표시: Copyright (c) Philip Bergqvist and contributors
- 사용 범위: 서울의 `type: Cafe`, 저장소에 `closed: true`가 표시되지 않은 미검증 후보 중 직접 대응되는 Wi-Fi·전원 값. 이 조건은 2026년 현재 영업 중임을 뜻하지 않음
- 제외: 저장소에 `closed: true`가 표시된 12개, 도서관 1개, 코워킹스페이스 3개, 리뷰 본문, 이미지, 외부 지도 콘텐츠
- 변경 표시: `power`·`wifi` 점수를 서비스 enum으로 축약한다. `vacancy`는 좌석 수가 아니므로
  `seat_level`로 변환하지 않는다. 변환값은 `facility_report(PENDING)`으로 적재한다.
- 공유 조건: 이 데이터에서 파생해 배포하는 시드 데이터는 CC BY-SA 4.0과 출처·변경 표시를 유지한다.

라이선스 원문(사용 커밋 고정): <https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/LICENSE>  
CC BY-SA 4.0: <https://creativecommons.org/licenses/by-sa/4.0/>

## 소상공인시장진흥공단 상가(상권)정보

- 원본: <https://www.data.go.kr/data/15083033/fileData.do>
- 이용허락범위: 제한 없음
- 사용 범위: 역 주변 카페 후보의 상호·업종·주소·좌표 보조 확인
- 제한: 수도권 전체 상가를 `curated_place`로 복제하지 않고, 공부 시설값의 근거로 사용하지 않는다.

## 서울시 일반·휴게음식점 인허가 정보

- 원본: <https://data.seoul.go.kr/dataList/OA-16094/S/1/datasetView.do>, <https://data.seoul.go.kr/dataList/OA-16095/S/1/datasetView.do>
- 사용 범위: 이미 확보한 awesome-cafe 서울 영업 후보 16곳의 도로명주소와 공공 투영좌표 보조
- 변환: 원본 X·Y를 `EPSG:5174`로 판정한 뒤 WGS84 위도·경도로 변환
- 근거 파일: `src/test/resources/place/awesome-cafe-seoul-permit-coordinates.tsv`
- 제한: 카페 발견용 전체 마스터, 시설값 근거, 영업·폐업 자동 판정에는 사용하지 않는다.

## Daum 블로그 검색 API

- 문서: <https://developers.kakao.com/docs/ko/daum-search/common>
- 사용 범위: 시설 근거를 검수할 블로그 URL과 게시일 후보 탐색
- 저장하지 않는 값: 검색 제목·요약문, 블로그 본문·이미지
- 검색 결과만으로 시설값을 자동 승인하지 않는다.

## MVP에서 제외한 출처

- TourAPI: 관광 콘텐츠 중심이라 수도권 일반 스터디 카페 원천으로 부적합
- Foursquare: 국내 장소 매칭률과 저장·학습 조건이 현재 목적에 부적합
- OpenStreetMap: 시설 태그가 희박하고 ODbL 데이터베이스 의무를 추가로 관리해야 함
- 네이버·카카오 지도 리뷰 원문: 공개 API가 아닌 화면 콘텐츠를 복제하지 않음
