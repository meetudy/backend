-- 2026-09-07 사용자 전달 팀 결정: V6 초기 GitHub 후보 39곳을 승인한다.
-- 로그인 불가·DISABLED 계정은 이번 일괄 승인 주체를 기록하기 위한 용도다.
-- 좌표 없는 9곳도 승인하되 역 연결은 만들지 않는다. 추천 반경은 별도 결정한다.
-- 출처와 기존 관찰일은 유지한다. 이번 승인일을 현장 확인일로 기록하지 않는다.

CREATE TEMPORARY TABLE approval_guard (n INT NOT NULL CHECK (n = 39));
CREATE TEMPORARY TABLE initial_approval AS
SELECT * FROM place_submission
WHERE submitter_type = 'SYSTEM' AND source_type = 'GITHUB'
  AND submission_status = 'PENDING' AND created_at = '2026-09-01 00:00:00'
  AND note LIKE '원본 키: %';

START TRANSACTION;
INSERT INTO approval_guard SELECT COUNT(*) FROM initial_approval;

INSERT INTO admin (login_id, password_hash, display_name, admin_status, created_at, updated_at)
VALUES ('seed-team-approval-20260907', '!DISABLED-NO-LOGIN', '초기 시드 팀 승인 기록', 'DISABLED', NOW(), NOW());
SET @seed_reviewer_id = LAST_INSERT_ID();

INSERT INTO curated_place (
    name, road_address, place_type, visibility_status, kakao_place_id, kakao_place_url,
    latitude, longitude, power_level, seat_level, wifi_status, reservation_status, size_level,
    basic_source_type, basic_source_reference, basic_checked_at, created_at, updated_at
)
SELECT submitted_name, submitted_road_address, 'CAFE', 'ACTIVE',
       submitted_kakao_place_id, submitted_kakao_place_url,
       submitted_latitude, submitted_longitude,
       COALESCE(power_level, 'UNKNOWN'), COALESCE(seat_level, 'UNKNOWN'),
       COALESCE(wifi_status, 'UNKNOWN'), COALESCE(reservation_status, 'UNKNOWN'),
       COALESCE(size_level, 'UNKNOWN'), 'GITHUB', evidence_reference,
       '2026-08-31 00:00:00', NOW(), NOW()
FROM initial_approval;

-- 이름 단독으로 병합하지 않는다. 이번 시드의 주소와 고정 출처까지 일치시킨다.
INSERT INTO approval_guard
SELECT COUNT(*) FROM initial_approval s JOIN curated_place p
  ON p.name = s.submitted_name AND p.road_address = s.submitted_road_address
 AND p.basic_source_reference = s.evidence_reference;

UPDATE place_submission s
JOIN initial_approval i ON i.id = s.id
JOIN curated_place p ON p.name = i.submitted_name AND p.road_address = i.submitted_road_address
  AND p.basic_source_reference = i.evidence_reference
SET s.submission_status = 'APPROVED', s.resolved_curated_place_id = p.id,
    s.reviewed_by_admin_id = @seed_reviewer_id, s.reviewed_at = NOW(), s.rejection_reason = NULL;

COMMIT;
DROP TEMPORARY TABLE initial_approval;
DROP TEMPORARY TABLE approval_guard;
