-- GitHub 오픈 데이터에서 정규화한 수도권 카페 후보를 관리자 검수 대기함에 적재한다.
--
-- 원본 45곳 중 사용자가 폐업을 확인한 6곳은 제외한다. 나머지 39곳도 영업을 확정한
-- 승인 장소가 아니므로 curated_place가 아니라 place_submission(PENDING)에 넣는다.
-- 출처·라이선스·변환 규칙은 THIRD_PARTY_DATA_LICENSES.md에서 관리한다.

INSERT INTO place_submission (
    submitted_name,
    submitted_road_address,
    submitted_latitude,
    submitted_longitude,
    power_level,
    seat_level,
    wifi_status,
    reservation_status,
    size_level,
    submitter_type,
    source_type,
    submission_status,
    observed_at,
    evidence_reference,
    note,
    created_at
) VALUES
-- seed-key: awesome-cafe|README.md::서울::카페 루보브
('카페루보브', '서울특별시 성동구 마조로1길 6', 37.558366426, 127.039952375, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::카페 루보브', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::이디야커피 강남대치점
('이디야커피 강남대치점', '서울특별시 강남구 역삼로 415, 성진빌딩 1층', 37.501434405, 127.052327818, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::이디야커피 강남대치점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::엘피스
('엘피스카페 신촌점', '서울특별시 서대문구 연세로 38, 2층', 37.559192672, 126.938067533, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', '2026-08-31', 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::엘피스', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::요거프레소 한양대점
('요거프레소 한양대점', '서울특별시 성동구 마조로1가길 3, 1층', 37.560477505, 127.039628578, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::요거프레소 한양대점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::모노블럭
('카페모노블럭', '서울특별시 마포구 와우산로23길 14', 37.553726306, 126.924518635, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::모노블럭', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::오플비
('오플비', '서울특별시 강동구 성내로3길 37, 목양교회 1·2층', 37.531656747, 127.123389208, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::오플비', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::프로토콜
('프로토콜 연희', '서울특별시 서대문구 연희로 109, 2층', 37.567804629, 126.931352478, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::프로토콜', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::여의도커피
('여의도커피', '서울특별시 영등포구 여의대방로 386, 진주상가 2층 211·212호', 37.518873465, 126.931958041, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::여의도커피', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::제주몰빵
('제주몰빵', '서울특별시 광진구 능동로 209, 세종대학교 학생회관 2층', 37.550734930, 127.074131186, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::제주몰빵', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::더 카페 신방
('더카페 신방', '서울특별시 서초구 남부순환로 2575, 신방빌딩 1층', 37.484592702, 127.032187273, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::더 카페 신방', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::쏠티캐빈 용산직영점
('쏠티캐빈 용산직영점', '서울특별시 용산구 새창로44길 10, 우경빌딩 1층', 37.534099528, 126.961571734, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::쏠티캐빈 용산직영점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::할리스 구로디지털단지역점
('할리스 구로디지털단지역점', '서울특별시 구로구 디지털로32나길 38, 서림빌딩 1층', 37.484577003, 126.901190829, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::할리스 구로디지털단지역점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::인크커피 가산점
('인크커피 가산점', '서울특별시 금천구 가산디지털2로 127-20, 1층 101·103호 및 2층 204호', 37.479306293, 126.878029871, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::인크커피 가산점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::북쌔즈
('북쌔즈', '서울특별시 강남구 테헤란로 311, 아남타워 2층 202호', 37.503829977, 127.044827844, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::북쌔즈', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::투썸플레이스 올림픽평화의문점
('투썸플레이스 올림픽평화의문점', '서울특별시 송파구 올림픽로 424, 올림픽공원 평화의광장 B1동', 37.521031512, 127.116165042, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::투썸플레이스 올림픽평화의문점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::서울::던킨 원더스청담
('던킨 원더스청담점', '서울특별시 강남구 도산대로 329, 1·2층', 37.523316820, 127.037869655, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::서울::던킨 원더스청담', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::인천::카페 더 노벰버 라운지
('더노벰버라운지 송도점', '인천 연수구 컨벤시아대로230번길 42 아라플라자 121호', NULL, NULL, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::인천::카페 더 노벰버 라운지', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::인천::카페 홀리데이인 인천 송도 더라운지
('홀리데이인 인천 송도 더라운지', '인천 연수구 인천타워대로 251 1층', NULL, NULL, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::인천::카페 홀리데이인 인천 송도 더라운지', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::인천::카페더스토리 인하대점
('STREET91', '인천 미추홀구 인하로91번길 4', NULL, NULL, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::인천::카페더스토리 인하대점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::인천::The november 라운지 송도테크노파크점
('더노벰버라운지 송도테크노파크점', '인천 연수구 송도과학로16번길 13-25 1층', NULL, NULL, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::인천::The november 라운지 송도테크노파크점', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::경기::카페 델로
('카페델로', '경기 수원시 영통구 인계로 254', NULL, NULL, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::경기::카페 델로', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::경기::카페드플로르 한경점 (Cafe de Flore)
('카페드플로르 한경점', '경기도 안성시 비룡5길 18', NULL, NULL, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::경기::카페드플로르 한경점 (Cafe de Flore)', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::경기::오브제커피
('오브제커피', '경기 하남시 미사강변중앙로 164 미타워 3층', NULL, NULL, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::경기::오브제커피', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::경기::쿠아모스
('쿠아모스', '경기 의정부시 시민로121번길 8', NULL, NULL, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::경기::쿠아모스', '2026-09-01 00:00:00'),
-- seed-key: awesome-cafe|README.md::경기::The november 라운지 하남풍산역
('더노벰버라운지 하남풍산점', '경기 하남시 미사강변한강로 420', NULL, NULL, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/utilForever/awesome-cafe/blob/075df34db347ba2a2c836171d37f4bc8feb6f48d/README.md', '원본 키: awesome-cafe|README.md::경기::The november 라운지 하남풍산역', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/52-lab.md
('#52LAB', '-ga, 9-15 Hoehyeon-dong 3(sam)-ga, Jung District, Seoul, South Korea', 37.55965023092325, 126.98377617692954, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/52-lab.md', '원본 키: cafeandcowork|data/seoul/52-lab.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/connect-to-toyota-motors-korea.md
('커넥트투', 'Jamsil 6(yuk)-dong, Songpa-gu Seoul South Korea', 37.514146, 127.105117, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/connect-to-toyota-motors-korea.md', '원본 키: cafeandcowork|data/seoul/connect-to-toyota-motors-korea.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/debunk.md
('디벙크', '30 Seongji 1-gil, Hapjeong-dong, Mapo-gu, Seoul, South Korea', 37.547918, 126.915080, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/debunk.md', '원본 키: cafeandcowork|data/seoul/debunk.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/gongmyeong.md
('카페공명 연남점', '146-8 Donggyo-dong, Mapo-gu, Seoul, South Korea', 37.55984390331602, 126.92629512530824, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/gongmyeong.md', '원본 키: cafeandcowork|data/seoul/gongmyeong.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/intelligentsia.md
('인텔리젠시아 커피 명동', '63 Sogong-ro, Jung District, Seoul, South Korea', 37.560280595118996, 126.98138392883597, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/intelligentsia.md', '원본 키: cafeandcowork|data/seoul/intelligentsia.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/ntee.md
('카페 느티', '서울특별시 중구 을지로 97', 37.5663301, 126.9886948, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/ntee.md', '원본 키: cafeandcowork|data/seoul/ntee.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/paul-bassett.md
('폴바셋 NC타워삼성점', '509 Teheran-ro, Samseong 1(il)-dong, Gangnam-gu, Seoul, South Korea', 37.507702, 127.058247, 'NONE', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/paul-bassett.md', '원본 키: cafeandcowork|data/seoul/paul-bassett.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/sector-coffee-roasters.md
('섹터커피로스터스 을지로점', 'Seoul, Jung District, Mareunnae-ro, 43 1층', 37.564578995592456, 126.99264189997982, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/sector-coffee-roasters.md', '원본 키: cafeandcowork|data/seoul/sector-coffee-roasters.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/starbucks-myeongdong.md
('스타벅스 명동길점', '서울특별시 중구 충무로2가 명동10길 41', 37.5620477, 126.9857861, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/starbucks-myeongdong.md', '원본 키: cafeandcowork|data/seoul/starbucks-myeongdong.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/starbucks.md
('스타벅스 선릉동신빌딩R점', '409 Teheran-ro, Samseong-dong, Gangnam-gu, Seoul, South Korea', 37.505275, 127.050389, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/starbucks.md', '원본 키: cafeandcowork|data/seoul/starbucks.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/sulbing.md
('설빙 서울명동2호점', '４−２ Myeong-dong 2(i)-ga, Jung District, Seoul, South Korea', 37.56293345871827, 126.98580421931342, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/sulbing.md', '원본 키: cafeandcowork|data/seoul/sulbing.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/the-coffee-bean-tea-leaf.md
('커피빈 도심공항점', 'Samseong 1(il)-dong, 강남구 서울 South Korea', 37.509645, 127.058720, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/the-coffee-bean-tea-leaf.md', '원본 키: cafeandcowork|data/seoul/the-coffee-bean-tea-leaf.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/twosome-sinsa.md
('투썸플레이스 강남신사점', '서울 강남구 강남대로152길 22 1,2층 투썸플레이스강남신사점', 37.517406, 127.021253, 'MANY', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/twosome-sinsa.md', '원본 키: cafeandcowork|data/seoul/twosome-sinsa.md', '2026-09-01 00:00:00'),
-- seed-key: cafeandcowork|data/seoul/upnd-coffee-roasters.md
('어펜드커피로스터스', 'South Korea, Seoul, Jung District, Myeongdong 3-gil, 17 충일빌딩 2층', 37.564514475688966, 126.98342630068778, 'FEW', NULL, 'AVAILABLE', NULL, NULL, 'SYSTEM', 'GITHUB', 'PENDING', NULL, 'https://github.com/pqvst/cafeandcowork/blob/7d450c454d63e891acf0be0f543c44c2bfab5aa3/data/seoul/upnd-coffee-roasters.md', '원본 키: cafeandcowork|data/seoul/upnd-coffee-roasters.md', '2026-09-01 00:00:00');
