-- 역할: 제보 시각 정밀도를 통일하고 실제로 알린 제보 ID를 보관한다.
-- 기존 초 단위 값은 그대로 보존된다. 과거에 버린 소수점은 복원하지 않는다.
ALTER TABLE place_submission MODIFY COLUMN created_at DATETIME(6) NOT NULL;
CREATE TABLE submission_notification_receipt (
    submission_id BIGINT NOT NULL PRIMARY KEY,
    job_id BIGINT NOT NULL,
    CONSTRAINT fk_notification_receipt_submission FOREIGN KEY (submission_id) REFERENCES place_submission(id),
    CONSTRAINT fk_notification_receipt_job FOREIGN KEY (job_id) REFERENCES submission_notification_job(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
