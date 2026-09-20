-- 역할: 일별 제보 알림의 집계 범위와 미완료 작업을 보관한다.
-- 시각은 기존 제보와 같은 Asia/Seoul 로컬 시각. 실행 잠금·소비자 연결은 후속 단계다.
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
