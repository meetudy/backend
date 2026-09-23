-- 기존 앱/쓰기 작업을 중지하고 백업한 뒤 실행한다.
-- 미사용 원본 테이블은 하나라도 데이터가 있으면 모든 DROP 전에 중단한다.
-- 임시 테이블의 PK 충돌을 이용하므로 저장 프로시저 권한이나 sql_mode에 의존하지 않는다.
CREATE TEMPORARY TABLE v23_require_empty_legacy_tables (
    id INT NOT NULL PRIMARY KEY
);
INSERT INTO v23_require_empty_legacy_tables VALUES (1);
INSERT INTO v23_require_empty_legacy_tables SELECT 1 WHERE EXISTS (SELECT 1 FROM place);
INSERT INTO v23_require_empty_legacy_tables SELECT 1 WHERE EXISTS (SELECT 1 FROM station_collection);
INSERT INTO v23_require_empty_legacy_tables SELECT 1 WHERE EXISTS (SELECT 1 FROM facility_report);
DROP TEMPORARY TABLE v23_require_empty_legacy_tables;

-- 자식 테이블부터 제거한다. 장소/제보/사진/별점/식별자 원본은 변경하지 않는다.
DROP TABLE place;
DROP TABLE station_collection;
DROP TABLE facility_report;
-- 현재 좌표로 재계산 가능한 결과만 제거한다. 새 앱은 조회 시 동일한 800m 규칙을 적용한다.
DROP TABLE curated_place_station;
