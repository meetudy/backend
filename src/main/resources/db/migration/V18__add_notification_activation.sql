-- 역할: 최초 활성화 시각을 재시작/재활성화 이후에도 보존한다. 행은 명시적 활성화 때만 생성한다.
CREATE TABLE submission_notification_activation (
    id TINYINT NOT NULL PRIMARY KEY,
    activated_at DATETIME(6) NOT NULL,
    CONSTRAINT ck_submission_notification_activation_singleton CHECK (id = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
