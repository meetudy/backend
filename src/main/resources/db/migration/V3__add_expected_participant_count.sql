-- 예상 인원은 모임 화면의 진행률(예: 2/4)을 표시하기 위한 값이다.
-- 실제 참여 인원은 participant 행 개수로 계산하므로 room에 중복 저장하지 않는다.
-- 기존 room 행이 있더라도 마이그레이션할 수 있게 3으로 채운 뒤 기본값은 제거한다.

ALTER TABLE room
    ADD COLUMN expected_participant_count INT NOT NULL DEFAULT 3 AFTER title,
    ADD CONSTRAINT chk_room_expected_participant_count
        CHECK (expected_participant_count >= 3);

ALTER TABLE room
    ALTER COLUMN expected_participant_count DROP DEFAULT;
