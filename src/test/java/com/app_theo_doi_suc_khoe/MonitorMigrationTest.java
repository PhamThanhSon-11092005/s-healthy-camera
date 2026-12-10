package com.app_theo_doi_suc_khoe;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.util.UUID;
import java.util.Objects;
import static org.assertj.core.api.Assertions.assertThat;

class MonitorMigrationTest {
    @Test
    void upgradesV9CameraWithViewingGrantAndLeavesMonitoringDisabled() {
        String url = System.getenv("MONITOR_MIGRATION_TEST_URL");
        String user = "sa";
        String password = "";
        if (url == null) {
            url = "jdbc:h2:mem:monitor_upgrade_" + UUID.randomUUID() + ";MODE=PostgreSQL";
        } else {
            user = Objects.requireNonNull(System.getenv("MONITOR_MIGRATION_TEST_USER"));
            password = System.getenv().getOrDefault("MONITOR_MIGRATION_TEST_PASSWORD", "");
        }
        try (var source = new SingleConnectionDataSource(url, user, password, true)) {
            Flyway.configure().dataSource(source).target("9").load().migrate();
            var db = new JdbcTemplate(source);
            UUID owner = UUID.randomUUID();
            UUID viewer = UUID.randomUUID();
            UUID camera = UUID.randomUUID();
            for (UUID account : new UUID[]{owner, viewer}) {
                db.update("""
                        INSERT INTO users(id, created_at, updated_at, full_name, email, password_hash)
                        VALUES (?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'Test', ?, 'fixture')
                        """, account, account + "@example.test");
            }
            db.update("""
                    INSERT INTO cameras(id, created_at, updated_at, owner_id, name, stream_url_encrypted, enabled, status)
                    VALUES (?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, 'Family', 'unchanged', TRUE, 'NOT_CONNECTED')
                    """, camera, owner);
            db.update("INSERT INTO camera_view_grants(camera_id, user_id) VALUES (?, ?)", camera, viewer);

            Flyway.configure().dataSource(source).load().migrate();

            assertThat(db.queryForObject("SELECT monitor_enabled FROM cameras WHERE id=?", Boolean.class, camera)).isFalse();
            assertThat(db.queryForObject("SELECT stream_url_encrypted FROM cameras WHERE id=?", String.class, camera))
                    .isEqualTo("unchanged");
            assertThat(db.queryForList("SELECT user_id FROM camera_view_grants WHERE camera_id=?", UUID.class, camera))
                    .containsExactly(viewer);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM camera_ai_alerts", Integer.class)).isZero();
        }
    }
}

