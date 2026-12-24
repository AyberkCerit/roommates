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
                "SELECT username FROM users WHERE username IN ('admin', 'ayse', 'mehmet', 'pasif')", String.class))
                .hasSize(4);
        assertThat(veritabani.queryForList("SELECT name FROM roles", String.class))
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
        assertThat(rolleri(veritabani, "admin")).containsExactly("ROLE_ADMIN", "ROLE_USER");
        assertThat(rolleri(veritabani, "ayse")).containsExactly("ROLE_USER");
    }

    @Test
    void existingDatabase_isBaselinedWithoutDataLoss() throws SQLException {
        JdbcTemplate eski = vizeSemasi();
        kullaniciEkle(eski, 1, "eski");
        eski.update("INSERT INTO rooms (created_at, max_members, name, type, visibility, owner_id) "
                + "VALUES (NOW(6), 4, 'Eski Oda', 'STUDY', 'PUBLIC', 1)");

        tasi(eski);

        assertThat(eski.queryForList("SELECT type FROM flyway_schema_history", String.class))
                .contains("BASELINE");
        assertThat(eski.queryForList("SELECT CONCAT(name, '/', type, '/', visibility) FROM rooms", String.class))
                .containsExactly("Eski Oda/STUDY/PUBLIC");
    }

    @Test
    void existingRoles_becomeUserAndAdmin() throws SQLException {
        JdbcTemplate eski = vizeSemasi();
        eski.update("INSERT INTO roles (id, name) VALUES (1, 'ROLE_VIEWER'), (2, 'ROLE_EDITOR'), (3, 'ROLE_ADMIN')");
        kullaniciEkle(eski, 1, "admin", 1, 2, 3);
        kullaniciEkle(eski, 2, "editor", 1, 2);
        kullaniciEkle(eski, 3, "viewer", 1);
        kullaniciEkle(eski, 4, "rolsuz");

        tasi(eski);

        assertThat(rolleri(eski, "admin")).containsExactly("ROLE_ADMIN", "ROLE_USER");
        assertThat(rolleri(eski, "editor")).containsExactly("ROLE_USER");
        assertThat(rolleri(eski, "viewer")).containsExactly("ROLE_USER");
        assertThat(rolleri(eski, "rolsuz")).containsExactly("ROLE_USER");
        assertThat(eski.queryForList("SELECT name FROM roles", String.class))
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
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

    /** Flyway'den önceki hâl: tablolar var, sürüm geçmişi yok. */
    private static JdbcTemplate vizeSemasi() throws SQLException {
        TestDatabase.Schema sema = TestDatabase.createSchema();
        DataSource kaynak = new DriverManagerDataSource(sema.url(), sema.username(), sema.password());
        try (Connection baglanti = kaynak.getConnection()) {
            ScriptUtils.executeSqlScript(baglanti, new EncodedResource(
                    new ClassPathResource("db/migration/V1__baseline.sql"), StandardCharsets.UTF_8));
        }
        return new JdbcTemplate(kaynak);
    }

    /** Uygulamanın kendi Flyway ayarlarıyla, yalnız veri kaynağı değiştirilerek. */
    private void tasi(JdbcTemplate hedef) {
        Flyway.configure()
                .configuration(uygulamaFlywayi.getConfiguration())
                .dataSource(hedef.getDataSource())
                .load()
                .migrate();
    }

    private static void kullaniciEkle(JdbcTemplate hedef, long id, String ad, long... rolIdleri) {
        hedef.update("INSERT INTO users (id, created_at, display_name, email, enabled, password, username) "
                + "VALUES (?, NOW(6), ?, ?, 1, 'x', ?)", id, ad, ad + "@example.com", ad);
        for (long rolId : rolIdleri) {
            hedef.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", id, rolId);
        }
    }

    private static List<String> rolleri(JdbcTemplate hedef, String kullaniciAdi) {
        return hedef.queryForList("SELECT r.name FROM roles r JOIN user_roles ur ON ur.role_id = r.id "
                + "JOIN users u ON u.id = ur.user_id WHERE u.username = ? ORDER BY r.name", String.class, kullaniciAdi);
    }
}
