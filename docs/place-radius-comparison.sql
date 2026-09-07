-- 초기 우선순위 15개 역만 대상으로 한 일회성 반경 비교. 런타임 조회 코드가 아니다.
-- 이 목록에는 동명이역 양평이 없으므로 station_name별 노드 평균을 사용할 수 있다.
-- 출입구 또는 보행 경로가 아닌 역 노드 평균 좌표에서의 직선거리다.
WITH centers AS (
 SELECT station_name, ROUND(AVG(latitude),7) lat, ROUND(AVG(longitude),7) lon
 FROM station_nodes
 WHERE station_name IN ('서울','왕십리','노량진','디지털미디어시티','홍대입구',
 '신도림','용산','공덕','이촌','가산디지털단지','청량리','김포공항','금정','이수','신길')
 GROUP BY station_name
), distances AS (
 SELECT c.station_name, p.id,
 ST_Distance_Sphere(POINT(c.lon,c.lat),POINT(p.longitude,p.latitude),6371000) meters
 FROM centers c CROSS JOIN curated_place p
 WHERE p.visibility_status='ACTIVE' AND p.latitude IS NOT NULL AND p.longitude IS NOT NULL
)
SELECT station_name, SUM(meters<=500) within_500m, SUM(meters<=800) within_800m,
 SUM(meters<=1000) within_1000m, SUM(meters<=1500) within_1500m
FROM distances GROUP BY station_name ORDER BY station_name;
