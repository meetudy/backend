package com.example.demo.notification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDateTime;
import java.util.Optional;

/** 역할: 최초 활성화 시각을 보존하고 DB 시각 기준 집계 범위를 계산한다. 부팅 시 자동 활성화하지 않는다. */
@Service
@ConditionalOnProperty(name = "app.notification.messaging-enabled", havingValue = "true")
public class NotificationActivationService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate writes;
    private final TransactionTemplate reads;

    public NotificationActivationService(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        writes = new TransactionTemplate(manager);
        writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        reads = new TransactionTemplate(manager);
        reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        reads.setReadOnly(true);
    }

    public LocalDateTime activateOnce() {
        return writes.execute(tx -> {
            // 첫 호출의 DB 시각만 저장한다. 중복 호출은 기존 행과 시각을 유지한다.
            jdbc.update("""
                    INSERT INTO submission_notification_activation(id, activated_at)
                    VALUES (1, TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6)))
                    ON DUPLICATE KEY UPDATE id = 1
                    """);
            return activation().orElseThrow();
        });
    }

    public Optional<NotificationWindowPlanner.Window> dueWindow() {
        return reads.execute(tx -> {
            var activated = activation();
            if (activated.isEmpty()) return Optional.empty();
            var completed = jdbc.queryForObject("""
                    SELECT MAX(window_end) FROM submission_notification_job
                    WHERE status IN ('SUCCEEDED','EMPTY') AND window_start >= ?
                    """, LocalDateTime.class, activated.orElseThrow());
            var now = jdbc.queryForObject("SELECT TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))", LocalDateTime.class);
            return NotificationWindowPlanner.due(activated.orElseThrow(), completed, now);
        });
    }

    private Optional<LocalDateTime> activation() {
        return jdbc.query("SELECT activated_at FROM submission_notification_activation WHERE id=1",
                (row, number) -> row.getTimestamp(1).toLocalDateTime()).stream().findFirst();
    }
}
