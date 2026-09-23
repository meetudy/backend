-- V22/V23 배포 전 대상 DB에서 실행하는 읽기 전용 확인. 사용자명/토큰/사진 본문은 출력하지 않는다.
-- 3개 레거시 중 하나라도 0이 아니면 제거 전에 보존/이전 계획을 세운다.
START TRANSACTION READ ONLY;
SELECT version, description, success
FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;
SELECT 'place' AS table_name, COUNT(*) AS rows_to_preserve FROM place
UNION ALL SELECT 'station_collection', COUNT(*) FROM station_collection
UNION ALL SELECT 'facility_report', COUNT(*) FROM facility_report;
SELECT 'curated_place', COUNT(*) FROM curated_place
UNION ALL SELECT 'place_identity', COUNT(*) FROM place_identity
UNION ALL SELECT 'place_submission', COUNT(*) FROM place_submission
UNION ALL SELECT 'place_submission_photo', COUNT(*) FROM place_submission_photo
UNION ALL SELECT 'curated_place_station_derived', COUNT(*) FROM curated_place_station;
COMMIT;
