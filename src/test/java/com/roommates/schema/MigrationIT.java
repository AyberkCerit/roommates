package com.roommates.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.flywaydb.core.Flyway;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import com.roommates.interview.InterviewSession;
import com.roommates.room.Room;
import com.roommates.room.RoomMembership;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestDatabase;

class MigrationIT extends AbstractIT {
    private JdbcTemplate veritabani;
    private Flyway uygulamaFlywayi;
    private SessionFactory hibernate;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        uygulamaFlywayi = baglam.getBean(Flyway.class);
        hibernate = baglam.getBean(EntityManagerFactory.class).unwrap(SessionFactory.class);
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

    /** Sunucunun saat dilimi ne olursa olsun geçiş anı, uygulamanın okuduğu biçimde (UTC) yazılmalıdır. */
    @ParameterizedTest
    @ValueSource(strings = {"+00:00", "+05:00", "-08:00"})
    void migration_setsLastActivityToNow(String oturumDilimi) throws SQLException {
        JdbcTemplate eski = vizeSemasi(oturumDilimi);
        tasi(eski, "3");
        kullaniciEkle(eski, 1, "sahip");
        eskiOdaEkle(eski, 1, "WATCH", 4, 1);

        Instant once = Instant.now();
        tasi(eski);

        uygulamaGibiOku(eski, oturum -> {
            Room oda = oturum.find(Room.class, 1L);
            assertThat(oda.getCreatedAt()).isEqualTo("2026-11-10T09:00:00Z");
            assertThat(oda.getLastActivityAt()).isCloseTo(once, within(3, ChronoUnit.MINUTES));
            RoomMembership uyelik = oturum
                    .createSelectionQuery("FROM RoomMembership", RoomMembership.class).getSingleResult();
            assertThat(uyelik.getJoinedAt()).isCloseTo(once, within(3, ChronoUnit.MINUTES));
        });
    }

    @Test
    void migration_buildsMembershipsFromExistingRecords() throws SQLException {
        JdbcTemplate eski = vizeSemasi();
        tasi(eski, "3");
        for (int i = 1; i <= 5; i++) {
            kullaniciEkle(eski, i, "kisi" + i);
        }
        // Kişi 1 birinci odada hem sahip hem mülakatçı hem video ekleyen; kişi 2 iki mülakatta ve bir videoda.
        eskiOdaEkle(eski, 1, "INTERVIEW", 10, 1);
        eskiMulakatEkle(eski, 1, 1, 2);
        eskiMulakatEkle(eski, 1, 2, 3);
        eskiVideoEkle(eski, 1, 1);
        eskiVideoEkle(eski, 1, 2);
        eskiOdaEkle(eski, 2, "WATCH", 6, 2);
        eskiVideoEkle(eski, 2, 4);
        eskiVideoEkle(eski, 2, 4);
        eskiOdaEkle(eski, 3, "STUDY", 5, 1);

        tasi(eski);

        assertThat(eski.queryForList("SELECT CONCAT(room_id, '/', user_id, '/', role) "
                + "FROM room_memberships ORDER BY room_id, user_id", String.class))
                .containsExactly("1/1/OWNER", "1/2/MEMBER", "1/3/MEMBER", "2/2/OWNER", "2/4/MEMBER", "3/1/OWNER");
        assertThat(eski.queryForList("SELECT max_members FROM rooms ORDER BY id", Integer.class))
                .containsExactly(2, 6, 5);
        assertThat(eski.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = 'rooms'", String.class))
                .contains("last_activity_at").doesNotContain("closes_at");
    }

    @Test
    void memberships_areUniqueAndFollowTheirRoomAndUser() throws SQLException {
        JdbcTemplate sema = vizeSemasi();
        tasi(sema, "3");
        kullaniciEkle(sema, 1, "sahip");
        kullaniciEkle(sema, 2, "uye");
        eskiOdaEkle(sema, 1, "WATCH", 4, 1);
        eskiOdaEkle(sema, 2, "WATCH", 4, 1);
        tasi(sema);
        String uyeEkle = "INSERT INTO room_memberships (room_id, user_id, role, joined_at) "
                + "VALUES (?, ?, 'MEMBER', UTC_TIMESTAMP(6))";
        sema.update(uyeEkle, 1, 2);
        sema.update(uyeEkle, 2, 2);

        assertThatThrownBy(() -> sema.update(uyeEkle, 1, 2)).isInstanceOf(DuplicateKeyException.class);

        sema.update("DELETE FROM rooms WHERE id = 1");
        assertThat(uyelikleri(sema)).containsExactly("2/1", "2/2");
        sema.update("DELETE FROM user_roles WHERE user_id = 2");
        sema.update("DELETE FROM users WHERE id = 2");
        assertThat(uyelikleri(sema)).containsExactly("2/1");
    }

    @Test
    void bans_areUniqueAndFollowTheirRoomAndUser() throws SQLException {
        JdbcTemplate sema = vizeSemasi();
        tasi(sema, "3");
        kullaniciEkle(sema, 1, "sahip");
        kullaniciEkle(sema, 2, "engelli");
        eskiOdaEkle(sema, 1, "WATCH", 4, 1);
        eskiOdaEkle(sema, 2, "WATCH", 4, 1);
        tasi(sema);
        String engelEkle = "INSERT INTO room_bans (room_id, user_id, banned_at) VALUES (?, ?, UTC_TIMESTAMP(6))";
        String engeller = "SELECT CONCAT(room_id, '/', user_id) FROM room_bans ORDER BY room_id, user_id";
        sema.update(engelEkle, 1, 2);
        sema.update(engelEkle, 2, 2);

        assertThatThrownBy(() -> sema.update(engelEkle, 1, 2)).isInstanceOf(DuplicateKeyException.class);

        sema.update("DELETE FROM rooms WHERE id = 1");
        assertThat(sema.queryForList(engeller, String.class)).containsExactly("2/2");
        sema.update("DELETE FROM user_roles WHERE user_id = 2");
        sema.update("DELETE FROM users WHERE id = 2");
        assertThat(sema.queryForList(engeller, String.class)).isEmpty();
    }

    @Test
    void invites_haveUniqueCaseSensitiveCodesAndFollowTheirRoom() throws SQLException {
        JdbcTemplate sema = vizeSemasi();
        tasi(sema, "3");
        kullaniciEkle(sema, 1, "sahip");
        kullaniciEkle(sema, 2, "moderator");
        eskiOdaEkle(sema, 1, "WATCH", 4, 1);
        eskiOdaEkle(sema, 2, "WATCH", 4, 1);
        tasi(sema);
        String davetEkle = "INSERT INTO room_invites (room_id, created_by_id, code, revoked, created_at) "
                + "VALUES (?, ?, ?, 0, UTC_TIMESTAMP(6))";
        String davetler = "SELECT CONCAT(room_id, '/', code, '/', COALESCE(created_by_id, '-')) "
                + "FROM room_invites ORDER BY id";
        sema.update(davetEkle, 1, 2, "abc");
        sema.update(davetEkle, 2, 2, "ABC");

        assertThatThrownBy(() -> sema.update(davetEkle, 2, 2, "abc")).isInstanceOf(DuplicateKeyException.class);

        sema.update("DELETE FROM rooms WHERE id = 1");
        sema.update("DELETE FROM user_roles WHERE user_id = 2");
        sema.update("DELETE FROM users WHERE id = 2");
        assertThat(sema.queryForList(davetler, String.class)).containsExactly("2/ABC/-");
    }

    @Test
    void interviews_keepEveryStatusAndGetTwoRounds() throws SQLException {
        JdbcTemplate sema = vizeSemasi();
        tasi(sema, "3");
        kullaniciEkle(sema, 1, "bir");
        kullaniciEkle(sema, 2, "iki");
        eskiOdaEkle(sema, 1, "INTERVIEW", 2, 1);
        for (String durum : List.of("SCHEDULED", "IN_PROGRESS", "COMPLETED")) {
            sema.update("INSERT INTO interview_sessions (category, question, scheduled_at, status, topic, "
                    + "candidate_id, interviewer_id, room_id) "
                    + "VALUES ('TECHNICAL', ?, '2026-11-10 09:00:00', ?, 'Java', 2, 1, 1)", "Soru " + durum, durum);
        }

        tasi(sema);

        assertThat(sema.queryForList("SELECT CONCAT(question_round1, '/', status, '/', "
                + "COALESCE(question_round2, '-')) FROM interview_sessions ORDER BY id", String.class))
                .containsExactly("Soru SCHEDULED/SCHEDULED/-", "Soru IN_PROGRESS/ROUND_1/-",
                        "Soru COMPLETED/COMPLETED/-");
        uygulamaGibiOku(sema, oturum -> assertThat(
                oturum.createSelectionQuery("FROM InterviewSession", InterviewSession.class).getResultList())
                .hasSize(3));
    }

    /** Geri bildirim oturumuyla silinir; hesabı silinen tarafın kimliği boşalır, satır kalır (HSP-10). */
    @Test
    void feedback_isUniquePerAuthorAndSurvivesDeletedPeople() {
        assertThat(veritabani.queryForList("SELECT CONCAT(constraint_name, ' ', delete_rule) "
                + "FROM information_schema.referential_constraints WHERE constraint_schema = DATABASE() "
                + "AND table_name = 'interview_feedbacks'", String.class))
                .containsExactlyInAnyOrder("fk_interview_feedbacks_session CASCADE",
                        "fk_interview_feedbacks_author SET NULL", "fk_interview_feedbacks_receiver SET NULL");
        assertThat(veritabani.queryForList("SELECT column_name FROM information_schema.statistics "
                + "WHERE table_schema = DATABASE() AND index_name = 'uk_interview_feedbacks_session_author' "
                + "AND non_unique = 0 ORDER BY seq_in_index", String.class))
                .containsExactly("session_id", "author_id");
    }

    /** Başlangıcı olmayan çalışan oturumun süresi hesaplanamaz; kapatılır, ötekilere dokunulmaz. */
    @Test
    void runningSessionWithoutStart_isClosed() throws SQLException {
        JdbcTemplate sema = vizeSemasi();
        tasi(sema, "3");
        kullaniciEkle(sema, 1, "sahip");
        eskiOdaEkle(sema, 1, "STUDY", 5, 1);
        String ekle = "INSERT INTO study_sessions (break_minutes, focus_minutes, rounds, started_at, status, title, "
                + "room_id) VALUES (5, 25, 4, ?, ?, 'Ders', 1)";
        sema.update(ekle, null, "RUNNING");
        sema.update(ekle, "2026-11-10 09:00:00", "RUNNING");
        sema.update(ekle, null, "PLANNED");

        tasi(sema);

        assertThat(sema.queryForList("SELECT CONCAT(status, '/', COALESCE(finished_at, '-')) "
                + "FROM study_sessions ORDER BY id", String.class))
                .containsExactly("FINISHED/-", "RUNNING/-", "PLANNED/-");
    }

    /** Geçmiş ve hesap silme (ODA-11, HSP-10): sütunlar boşalabilir, silinen kişi veritabanında boşalır. */
    @Test
    void historyColumns_keepOldRowsAndSurviveDeletedPeople() throws SQLException {
        JdbcTemplate sema = vizeSemasi();
        tasi(sema, "10");
        kullaniciEkle(sema, 1, "bir");
        kullaniciEkle(sema, 2, "iki");
        sema.update("INSERT INTO rooms (id, created_at, last_activity_at, max_members, name, type, visibility, "
                + "owner_id) VALUES (1, NOW(6), NOW(6), 2, 'Oda', 'INTERVIEW', 'PUBLIC', 1)");
        sema.update("INSERT INTO interview_sessions (category, question_round1, scheduled_at, status, topic, "
                + "candidate_id, interviewer_id, room_id) "
                + "VALUES ('TECHNICAL', 'Soru?', '2026-11-10 09:00:00', 'COMPLETED', 'Java', 2, 1, 1)");
        eskiVideoEkle(sema, 1, 2);

        tasi(sema);
        sema.update("DELETE FROM users WHERE id = 2");

        assertThat(sema.queryForList("SELECT CONCAT(interviewer_id, '/', COALESCE(candidate_id, '-'), '/', "
                + "room_id, '/', COALESCE(room_name, '-')) FROM interview_sessions", String.class))
                .containsExactly("1/-/1/-");
        assertThat(sema.queryForList("SELECT CONCAT(title, '/', COALESCE(added_by_id, '-')) "
                + "FROM video_queue_items", String.class)).containsExactly("Video/-");
        assertThat(sema.queryForList("SELECT CONCAT(table_name, '.', column_name) "
                + "FROM information_schema.columns WHERE table_schema = DATABASE() AND is_nullable = 'YES' "
                + "AND (table_name = 'interview_sessions' AND column_name IN "
                + "('room_id', 'interviewer_id', 'candidate_id', 'room_name') "
                + "OR table_name = 'video_queue_items' AND column_name = 'added_by_id' "
                + "OR table_name = 'study_participants' AND column_name IN "
                + "('session_id', 'room_name', 'session_title', 'focus_seconds'))", String.class))
                .hasSize(9);
    }

    private static JdbcTemplate vizeSemasi() throws SQLException {
        return vizeSemasi("SYSTEM");
    }

    /**
     * Flyway'den önceki hâl: tablolar var, sürüm geçmişi yok.
     *
     * @param oturumDilimi MySQL oturumlarının saat dilimi
     */
    private static JdbcTemplate vizeSemasi(String oturumDilimi) throws SQLException {
        TestDatabase.Schema sema = TestDatabase.createSchema();
        DriverManagerDataSource kaynak = new DriverManagerDataSource(sema.url(), sema.username(), sema.password());
        Properties ayarlar = new Properties();
        ayarlar.setProperty("sessionVariables", "time_zone='" + oturumDilimi + "'");
        kaynak.setConnectionProperties(ayarlar);
        try (Connection baglanti = kaynak.getConnection()) {
            ScriptUtils.executeSqlScript(baglanti, new EncodedResource(
                    new ClassPathResource("db/migration/V1__baseline.sql"), StandardCharsets.UTF_8));
        }
        return new JdbcTemplate(kaynak);
    }

    /** Uygulamanın kendi Flyway ayarlarıyla, yalnız veri kaynağı değiştirilerek. */
    private void tasi(JdbcTemplate hedef) {
        tasi(hedef, "latest");
    }

    private void tasi(JdbcTemplate hedef, String sonSurum) {
        Flyway.configure()
                .configuration(uygulamaFlywayi.getConfiguration())
                .dataSource(hedef.getDataSource())
                .target(sonSurum)
                .load()
                .migrate();
    }

    /** Uygulamanın kendi Hibernate ayarlarıyla, yalnız bağlantı değiştirilerek. */
    private void uygulamaGibiOku(JdbcTemplate hedef, Consumer<Session> okuma) throws SQLException {
        try (Connection baglanti = hedef.getDataSource().getConnection();
             Session oturum = hibernate.withOptions().connection(baglanti).openSession()) {
            okuma.accept(oturum);
        }
    }

    private static void eskiOdaEkle(JdbcTemplate hedef, long id, String tur, int enFazlaUye, long sahipId) {
        hedef.update("INSERT INTO rooms (id, closes_at, created_at, max_members, name, type, visibility, owner_id) "
                + "VALUES (?, NULL, '2026-11-10 09:00:00', ?, 'Eski Oda', ?, 'PUBLIC', ?)",
                id, enFazlaUye, tur, sahipId);
    }

    private static void eskiMulakatEkle(JdbcTemplate hedef, long odaId, long mulakatciId, long adayId) {
        hedef.update("INSERT INTO interview_sessions "
                + "(category, question, scheduled_at, status, topic, candidate_id, interviewer_id, room_id) "
                + "VALUES ('TECHNICAL', 'Soru?', '2026-11-10 09:00:00', 'SCHEDULED', 'Java', ?, ?, ?)",
                adayId, mulakatciId, odaId);
    }

    private static void eskiVideoEkle(JdbcTemplate hedef, long odaId, long ekleyenId) {
        hedef.update("INSERT INTO video_queue_items "
                + "(added_at, position, title, youtube_video_id, added_by_id, room_id) "
                + "VALUES ('2026-11-10 09:00:00', 1, 'Video', 'dQw4w9WgXcQ', ?, ?)", ekleyenId, odaId);
    }

    private static List<String> uyelikleri(JdbcTemplate hedef) {
        return hedef.queryForList("SELECT CONCAT(room_id, '/', user_id) FROM room_memberships "
                + "ORDER BY room_id, user_id", String.class);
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
