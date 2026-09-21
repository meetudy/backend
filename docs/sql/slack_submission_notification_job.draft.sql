-- 역사 초안: 실행하지 않는다. 현재 정식 정의는 V16~V20 및 docs/notification-current-contract.md.
-- 역할: 익명 제보 정기 알림 작업 테이블 검토용 초안.
-- 미적용. Flyway 마이그레이션이 아니며 실행/복구 정책 확정 후 정식 버전을 만든다.
-- 시각은 기존 place_submission.created_at과 동일한 Asia/Seoul 로컬 시각 기준.
CREATE TABLE submission_notification_job (
    id BIGINT NOT NULL AUTO_INCREMENT,
    window_start DATETIME(6) NOT NULL,
    window_end DATETIME(6) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_submission_notification_window_end UNIQUE (window_end),
    CONSTRAINT ck_submission_notification_window CHECK (window_start < window_end),
    CONSTRAINT ck_submission_notification_status
        CHECK (status IN ('PENDING', 'RETRY_WAIT', 'SUCCEEDED', 'FAILED', 'EMPTY')),
    CONSTRAINT ck_submission_notification_attempts CHECK (attempt_count >= 0),
    CONSTRAINT ck_submission_notification_next_attempt CHECK (
        (status IN ('PENDING', 'RETRY_WAIT') AND next_attempt_at IS NOT NULL)
        OR (status IN ('SUCCEEDED', 'FAILED', 'EMPTY') AND next_attempt_at IS NULL)
    ),
    INDEX idx_submission_notification_due (status, next_attempt_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
