-- 모임 예상 인원을 합의된 3~8명으로 제한한다. 실제 참가자 수 제한과는 별개다.
-- 기존 범위 밖 데이터가 있으면 변경을 실패시키며, 인원을 임의로 수정하지 않는다.
ALTER TABLE room
    DROP CHECK chk_room_expected_participant_count,
    ADD CONSTRAINT chk_room_expected_participant_count
        CHECK (expected_participant_count BETWEEN 3 AND 8);
