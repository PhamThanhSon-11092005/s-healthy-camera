package com.app_theo_doi_suc_khoe;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FamilyCameraMigrationTest {
    @Test
    void movesExistingCameraWithoutChangingSourceOrWideningViewerAccess() {
        try (var source = new SingleConnectionDataSource("jdbc:h2:mem:camera_upgrade_" + UUID.randomUUID()
                + ";MODE=PostgreSQL", "sa", "", true)) {
            verifyUpgrade(source);
        }
    }

    private void verifyUpgrade(SingleConnectionDataSource source) {
        Flyway.configure().dataSource(source).target("8").load().migrate();

        var jdbc = new JdbcTemplate(source);
        UUID owner = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();
        UUID profile = UUID.randomUUID();
        UUID camera = UUID.randomUUID();
        for (UUID account : new UUID[]{owner, viewer}) {
            jdbc.update("""
                    INSERT INTO users (id, created_at, updated_at, full_name, email, password_hash)
                    VALUES (?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'Test', ?, 'fixture')
                    """, account, account + "@example.test");
        }
        jdbc.update("""
                INSERT INTO care_profiles (id, created_at, updated_at, owner_id, full_name, date_of_birth, age_group, gender)
                VALUES (?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, 'Relative', ?, 'ELDERLY', 'UNSPECIFIED')
                """, profile, owner, LocalDate.of(1950, 1, 1));
        jdbc.update("""
                INSERT INTO profile_caregivers (id, created_at, updated_at, profile_id, user_id)
                VALUES (?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, ?)
                """, UUID.randomUUID(), profile, viewer);
        jdbc.update("""
                INSERT INTO cameras (id, created_at, updated_at, owner_id, profile_id, name, stream_url_encrypted, enabled, status)
                VALUES (?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, ?, 'Living room', 'original-ciphertext', true, 'NOT_CONNECTED')
                """, camera, owner, profile);
        jdbc.update("INSERT INTO camera_view_grants(camera_id,user_id) VALUES (?,?)", camera, viewer);

        Flyway.configure().dataSource(source).load().migrate();

        assertThat(jdbc.queryForObject("SELECT profile_id FROM cameras WHERE id=?", UUID.class, camera)).isNull();
        assertThat(jdbc.queryForObject("SELECT stream_url_encrypted FROM cameras WHERE id=?", String.class, camera))
                .isEqualTo("original-ciphertext");
        assertThat(jdbc.queryForObject("SELECT legacy_profile_id FROM camera_view_grants WHERE camera_id=?", UUID.class, camera))
                .isEqualTo(profile);
        jdbc.update("DELETE FROM care_profiles WHERE id=?", profile);
        assertThat(jdbc.queryForList("SELECT user_id FROM camera_view_grants WHERE camera_id=?", UUID.class, camera)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT owner_id FROM cameras WHERE id=?", UUID.class, camera)).isEqualTo(owner);
    }
}
