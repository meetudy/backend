-- 제보당 최대 한 번의 알림 완료 기록을 제보 행으로 이동한다.
-- 구버전 앱을 중지한 뒤 실행한다. 기존 완료 기록을 옮긴 후에만 원본 테이블을 제거한다.
ALTER TABLE place_submission
    ADD COLUMN notification_job_id BIGINT NULL,
    ADD INDEX idx_submission_notification_job (notification_job_id),
    ADD CONSTRAINT fk_submission_notification_job
        FOREIGN KEY (notification_job_id) REFERENCES submission_notification_job(id);

UPDATE place_submission s
    JOIN submission_notification_receipt r ON r.submission_id = s.id
SET s.notification_job_id = r.job_id;

DROP TABLE submission_notification_receipt;
