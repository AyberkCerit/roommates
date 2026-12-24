package com.roommates.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import com.roommates.support.AbstractIT;
import com.roommates.support.TestDatabase;

class MigrationIT extends AbstractIT {
    private JdbcTemplate veritabani;
    private Flyway uygulamaFlywayi;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        uygulamaFlywayi = baglam.getBean(Flyway.class);
    }

    @Test
    void freshDatabase_migratesAndSeeds() {
        assertThat(veritabani.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 0", Integer.class)).isZero();
        assertThat(veritabani.queryForList(
                "SELECT username FROM users WHERE username IN ('admin', 'editor', 'viewer', 'pasif')", String.class))
                .hasSize(4);
    }

    @Test
    void existingDatabase_isBaselinedWithoutDataLoss() throws SQLException {
        TestDatabase.Schema sema = TestDatabase.createSchema();
        DataSource eskiKaynak = new DriverManagerDataSource(sema.url(), sema.username(), sema.password());
        try (Connection baglanti = eskiKaynak.getConnection()) {
            ScriptUtils.executeSqlScript(baglanti, new EncodedResource(
                    new ClassPathResource("db/migration/V1__baseline.sql"), StandardCharsets.UTF_8));
        }
        JdbcTemplate eski = new JdbcTemplate(eskiKaynak);
        eski.update("INSERT INTO users (id, created_at, display_name, email, enabled, password, username) "
                + "VALUES (1, NOW(6), 'Eski Kullanıcı', 'eski@example.com', 1, 'x', 'eski')");
        eski.update("INSERT INTO rooms (created_at, max_members, name, type, visibility, owner_id) "
                + "VALUES (NOW(6), 4, 'Eski Oda', 'STUDY', 'PUBLIC', 1)");

        // Uygulamanın kendi Flyway ayarlarıyla, yalnız veri kaynağı değiştirilerek.
        Flyway.configure()
                .configuration(uygulamaFlywayi.getConfiguration())
                .dataSource(eskiKaynak)
                .load()
                .migrate();

        assertThat(eski.queryForList("SELECT type FROM flyway_schema_history", String.class))
                .contains("BASELINE");
        assertThat(eski.queryForList("SELECT CONCAT(name, '/', type, '/', visibility) FROM rooms", String.class))
                .containsExactly("Eski Oda/STUDY/PUBLIC");
    }

    @Test
    void enumColumns_areVarchar() {
        assertThat(veritabani.queryForList(
                "SELECT CONCAT(table_name, '.', column_name) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND data_type = 'enum'", String.class))
                .isEmpty();
        List<String> sutunlar = veritabani.queryForList(
                "SELECT CONCAT(table_name, '.', column_name, ' ', column_type, ' ', is_nullable) "
                        + "FROM information_schema.columns WHERE table_schema = DATABASE() "
                        + "AND column_name IN ('type', 'visibility', 'status', 'category') "
                        + "AND table_name IN ('rooms', 'study_sessions', 'interview_sessions')", String.class);
        assertThat(sutunlar).containsExactlyInAnyOrder(
                "rooms.type varchar(20) NO",
                "rooms.visibility varchar(20) NO",
                "study_sessions.status varchar(20) NO",
                "interview_sessions.category varchar(20) NO",
                "interview_sessions.status varchar(20) NO");
    }
}
