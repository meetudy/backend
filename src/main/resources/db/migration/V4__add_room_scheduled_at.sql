-- 모임 예정 일시는 결과·공유 화면에 표시하기 위한 선택값이다.
-- 중간지점 계산과 장소 영업시간 필터에는 사용하지 않는다.

ALTER TABLE room
    ADD COLUMN scheduled_at DATETIME NULL AFTER expected_participant_count;
