-- 202606 공공데이터, 상호·주소 대조 근거: docs/sbiz-coordinate-review-2026-09-08.md
-- 제출 원문·시설·기존 출처·확인일은 유지한다. 현재 영업 재확인이 아니다.
-- 좌표 없는 승인 장소 7곳만 변경하고 불일치 시 전체를 중단한다.
CREATE TEMPORARY TABLE coordinate_patch (name VARCHAR(100), address VARCHAR(255), lat DECIMAL(10,7), lon DECIMAL(10,7)) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
INSERT INTO coordinate_patch VALUES
('더노벰버라운지 송도점', '인천 연수구 컨벤시아대로230번길 42 아라플라자 121호', 37.3880879, 126.6349148),
('더노벰버라운지 송도테크노파크점', '인천 연수구 송도과학로16번길 13-25 1층', 37.3811591, 126.6621936),
('카페델로', '경기 수원시 영통구 인계로 254', 37.2638050, 127.0446207),
('카페드플로르 한경점', '경기도 안성시 비룡5길 18', 37.0130403, 127.2610326),
('오브제커피', '경기 하남시 미사강변중앙로 164 미타워 3층', 37.5614185, 127.1911876),
('쿠아모스', '경기 의정부시 시민로121번길 8', 37.7387595, 127.0490679),
('더노벰버라운지 하남풍산점', '경기 하남시 미사강변한강로 420', 37.5551772, 127.2057257);
CREATE TEMPORARY TABLE coordinate_guard (n INT NOT NULL CHECK (n = 7));
START TRANSACTION;
INSERT INTO coordinate_guard SELECT COUNT(*) FROM curated_place p JOIN coordinate_patch c ON p.name=c.name AND p.road_address=c.address WHERE p.latitude IS NULL AND p.longitude IS NULL AND p.visibility_status='ACTIVE' AND p.basic_source_type='GITHUB';
UPDATE curated_place p JOIN coordinate_patch c ON p.name=c.name AND p.road_address=c.address SET p.latitude=c.lat, p.longitude=c.lon, p.updated_at=NOW() WHERE p.latitude IS NULL AND p.longitude IS NULL AND p.visibility_status='ACTIVE' AND p.basic_source_type='GITHUB';
-- Flyway가 중간 조회를 실행할 수 있으므로 ROW_COUNT 대신 저장 결과를 직접 검증한다.
INSERT INTO coordinate_guard SELECT COUNT(*) FROM curated_place p JOIN coordinate_patch c ON p.name=c.name AND p.road_address=c.address WHERE p.latitude=c.lat AND p.longitude=c.lon;
COMMIT;
DROP TEMPORARY TABLE coordinate_guard;
DROP TEMPORARY TABLE coordinate_patch;


