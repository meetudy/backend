-- 역할: 여러 스케줄러의 중복 발행과 브로커 장애 시 빠른 반복을 2분 간격으로 제한한다.
ALTER TABLE submission_notification_job
    ADD COLUMN publish_not_before DATETIME(6) NULL;
