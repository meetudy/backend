-- 역할: 알림 소비자의 60초 실행권과 실행별 토큰을 보관한다. 기존 V16은 수정하지 않는다.
ALTER TABLE submission_notification_job
    ADD COLUMN execution_token VARCHAR(36) NULL,
    ADD COLUMN lease_until DATETIME(6) NULL,
    DROP CHECK ck_submission_notification_status,
    DROP CHECK ck_submission_notification_next_attempt,
    ADD CONSTRAINT ck_submission_notification_status CHECK (
        status IN ('PENDING', 'RETRY_WAIT', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'EMPTY')),
    ADD CONSTRAINT ck_submission_notification_next_attempt CHECK (
        (status IN ('PENDING', 'RETRY_WAIT') AND next_attempt_at IS NOT NULL)
        OR (status IN ('PROCESSING', 'SUCCEEDED', 'FAILED', 'EMPTY') AND next_attempt_at IS NULL)),
    ADD CONSTRAINT ck_submission_notification_lease CHECK (
        (status = 'PROCESSING' AND execution_token IS NOT NULL AND lease_until IS NOT NULL)
        OR (status <> 'PROCESSING' AND execution_token IS NULL AND lease_until IS NULL));
