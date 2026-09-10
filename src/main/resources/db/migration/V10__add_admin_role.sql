-- 기존 계정에 최소 권한을 부여한다. DISABLED 승인 기록 계정은 활성화하지 않는다.
ALTER TABLE admin
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'REVIEWER',
    ADD CONSTRAINT chk_admin_role CHECK (role IN ('REVIEWER', 'OPERATOR', 'SUPER_ADMIN'));
