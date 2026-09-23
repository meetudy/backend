package com.example.demo.notification;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.*;

/** 역할: 전용 MySQL의 새 검증 스키마에서 V21 완료 기록을 V22로 이전하고 FK 보존을 검증한다. */
@Tag("external")
class NotificationMigrationMysqlIntegrationTest {
    @Test
    void migratesExistingReceiptsWithoutChangingSubmissionsOrJobs() {
        String schema = "notification_migration_verify_" + Long.toUnsignedString(System.nanoTime());
        String base = "jdbc:mysql://127.0.0.1:3308/";
        String options = "?allowPublicKeyRetrieval=true&useSSL=false";
        var admin = new JdbcTemplate(new DriverManagerDataSource(base + options, "root", ""));
        admin.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
        try {
            var ds = new DriverManagerDataSource(base + schema + options, "root", "");
            Flyway.configure().dataSource(ds).target("21").cleanDisabled(true).load().migrate();
            var jdbc = new JdbcTemplate(ds);
            jdbc.update("""
                    INSERT INTO submission_notification_job(id,window_start,window_end,status,attempt_count)
                    VALUES(9000001,'2030-01-01 20:00:00','2030-01-02 20:00:00','SUCCEEDED',1)
                    """);
            for (long id = 9000001; id <= 9000003; id++) {
                jdbc.update("""
                        INSERT INTO place_submission(id,submitted_name,submitted_road_address,power_level,
                            submitter_type,submission_status,created_at)
                        VALUES(?,'migration test','test address','FEW','ANONYMOUS','PENDING','2030-01-02 19:00:00.123456')
                        """, id);
            }
            jdbc.update("INSERT INTO submission_notification_receipt VALUES(9000001,9000001),(9000002,9000001)");
            var before = jdbc.queryForList("SELECT id,submitted_name,created_at,submission_status FROM place_submission ORDER BY id");
            var jobsBefore = jdbc.queryForList("SELECT * FROM submission_notification_job ORDER BY id");
            Flyway.configure().dataSource(ds).cleanDisabled(true).load().migrate();
            assertEquals(before, jdbc.queryForList("SELECT id,submitted_name,created_at,submission_status FROM place_submission ORDER BY id"));
            assertEquals(jobsBefore, jdbc.queryForList("SELECT * FROM submission_notification_job ORDER BY id"));
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM place_submission WHERE notification_job_id=9000001", Integer.class));
            assertNull(jdbc.queryForObject("SELECT notification_job_id FROM place_submission WHERE id=9000003", Long.class));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=? AND table_name='submission_notification_receipt'", Integer.class, schema));
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                    () -> jdbc.update("DELETE FROM submission_notification_job WHERE id=9000001"));
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                    () -> jdbc.update("UPDATE place_submission SET notification_job_id=9000099 WHERE id=9000003"));
        } finally {
            // 이 테스트가 직접 생성한 고유 스키마만 정리한다. 서비스 DB 주소는 받지 않는다.
            admin.execute("DROP DATABASE " + schema);
        }
    }
}
