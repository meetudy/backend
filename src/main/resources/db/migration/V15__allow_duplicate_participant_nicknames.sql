-- 참가자는 id로 구분하고 닉네임은 중복 가능한 표시 이름으로 사용한다.
-- FK와 모임별 조회를 지원하는 인덱스를 먼저 추가하여 기존 UNIQUE를 안전하게 제거한다.
ALTER TABLE participant
    ADD INDEX idx_participant_room_id (room_id, id),
    DROP INDEX uk_participant_room_nickname;
