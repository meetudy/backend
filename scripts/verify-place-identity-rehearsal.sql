-- 원본을 읽기 전용 기준으로 삼아 복원 DB의 모든 기존 컬럼과 행을 양방향 비교한다.
SET SESSION group_concat_max_len = 1000000;
SELECT GROUP_CONCAT(CONCAT(
    'SELECT ''', table_name, ''' AS table_name, ',
    '(SELECT COUNT(*) FROM midpoint.`', table_name, '` a WHERE NOT EXISTS ',
    '(SELECT 1 FROM midpoint_restore_check_20260912.`', table_name, '` b WHERE ', predicates, ')) AS missing_or_changed, ',
    '(SELECT COUNT(*) FROM midpoint_restore_check_20260912.`', table_name, '` a WHERE NOT EXISTS ',
    '(SELECT 1 FROM midpoint.`', table_name, '` b WHERE ', predicates, ')) AS extra_or_changed'
) SEPARATOR ' UNION ALL ') INTO @comparison
FROM (
    SELECT TABLE_NAME AS table_name,
        GROUP_CONCAT(CONCAT('a.`', COLUMN_NAME, '` <=> b.`', COLUMN_NAME, '`')
            ORDER BY ORDINAL_POSITION SEPARATOR ' AND ') AS predicates
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'midpoint'
    GROUP BY TABLE_NAME
) definitions;
PREPARE comparison FROM @comparison;
EXECUTE comparison;
DEALLOCATE PREPARE comparison;

SELECT COUNT(*) AS original_identity_tables
FROM information_schema.TABLES
WHERE TABLE_SCHEMA = 'midpoint' AND TABLE_NAME = 'place_identity';

SELECT COUNT(*) AS restored_identities FROM midpoint_restore_check_20260912.place_identity;
SELECT COUNT(*) AS restored_station_links FROM midpoint_restore_check_20260912.curated_place_station;
