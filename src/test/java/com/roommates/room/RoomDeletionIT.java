package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;
import com.roommates.support.QueryCount;
import com.roommates.support.TestUsers.TestUser;

/** Oda silinince biten işler geçmişte kalır (ODA-11, HSP-08). */
@MockitoSpyBean(types = RoomRepository.class)
class RoomDeletionIT extends AbstractIT {
    private static final String GECMIS = "/api/me/history";
    private static final String MULAKATLAR = "/api/interview-sessions";

    private ApplicationContext baglam;
    private JdbcTemplate veritabani;
    private RoomRepository odaDeposu;

    private TestUser sahip;
    private TestUser uye;
    private Long mulakatOdasi;
    private Long calismaOdasi;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        odaDeposu = baglam.getBean(RoomRepository.class);
        sahip = users.create();
        uye = users.create();
        mulakatOdasi = rooms.create("Mülakat " + sahip.id(), sahip, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 2,
                Instant.now());
        rooms.addMember(mulakatOdasi, uye, RoomRole.MEMBER);
        calismaOdasi = calismaOdasi("Çalışma " + sahip.id());
    }

    @Test
    void deletedRooms_keepFinishedWorkInTheHistory() {
        Long biten = tamamlanmisMulakat("Java");
        geriBildirim(biten, sahip, 4, "İyiydi");
        geriBildirim(biten, uye, 2, "Zor sorular");
        Long yarim = mulakat("Yarım");
        assertThat(send(POST, sahip, "/api/rooms/" + mulakatOdasi + "/messages", "{\"content\": \"Selam\"}"))
                .hasStatus(HttpStatus.CREATED);
        Long izleme = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 4);
        assertThat(send(POST, sahip, "/api/rooms/" + izleme + "/videos",
                "{\"youtubeVideoId\": \"dQw4w9WgXcQ\", \"title\": \"Video\"}")).hasStatus(HttpStatus.CREATED);
        assertThat(send(POST, sahip, "/api/rooms/" + izleme + "/invites", "{}")).hasStatus(HttpStatus.CREATED);

        // 25+5 dakikalık dört tur, 10:00'da başladı. Üye iki kez girdi: 10:00-10:10 (600 sn odak) ve
        // 10:20-10:35 (10:20-10:25 ve 10:30-10:35, 600 sn). Toplam 1200 sn.
        Long ders = oturum(calismaOdasi, "Ders");
        bitmisYap(ders, "2026-12-01 10:00:00", "2026-12-01 11:55:00");
        katilim(ders, uye, "2026-12-01 10:00:00", "2026-12-01 10:10:00");
        katilim(ders, uye, "2026-12-01 10:20:00", "2026-12-01 10:35:00");
        // İki kez 90 saniye: ayrı ayrı 1'er dakika, toplamda ise saniyeler toplanır (1380 sn = 23 dk).
        for (String gun : List.of("2026-12-02", "2026-12-03")) {
            Long kisa = oturum(calismaOdasi, "Kısa " + gun);
            bitmisYap(kisa, gun + " 10:00:00", gun + " 11:55:00");
            katilim(kisa, uye, gun + " 10:00:00", gun + " 10:01:30");
        }
        Long planli = oturum(calismaOdasi, "Planlı");
        assertThat(send(POST, uye, katilimcilar(planli), null)).hasStatus(HttpStatus.CREATED);
        assertThat(send(DELETE, uye, katilimcilar(planli) + "/" + uye.id(), null)).hasStatus(HttpStatus.NO_CONTENT);
        Long calisan = oturum(calismaOdasi, "Süren");
        baslat(calisan);
        assertThat(send(POST, uye, katilimcilar(calisan), null)).hasStatus(HttpStatus.CREATED);
        veritabani.update("UPDATE study_sessions SET started_at = started_at - INTERVAL 10 MINUTE WHERE id = ?",
                calisan);
        veritabani.update("UPDATE study_participants SET joined_at = joined_at - INTERVAL 10 MINUTE "
                + "WHERE session_id = ?", calisan);
        Instant once = Instant.now().minusSeconds(1);

        assertThat(send(DELETE, sahip, "/api/rooms/" + mulakatOdasi, null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(DELETE, sahip, "/api/rooms/" + calismaOdasi, null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(DELETE, sahip, "/api/rooms/" + izleme, null)).hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult gecmis = gecmis(uye);
        assertThat((Integer) read(gecmis, "$.interviews.totalElements")).isEqualTo(1);
        Map<String, Object> mulakat = read(gecmis, "$.interviews.content[0]");
        assertThat(mulakat).containsEntry("topic", "Java").containsEntry("category", "TECHNICAL")
                .containsEntry("roomName", "Mülakat " + sahip.id()).containsEntry("role", "CANDIDATE")
                .containsEntry("otherName", sahip.username()).containsEntry("scheduledAt", "2027-01-05T10:00:00Z");
        assertThat((String) mulakat.get("questionRound1")).isNotBlank();
        assertThat((String) mulakat.get("questionRound2")).isNotBlank();
        assertThat((String) read(gecmis, "$.interviews.content[0].givenFeedback.comment")).isEqualTo("Zor sorular");
        assertThat((String) read(gecmis, "$.interviews.content[0].receivedFeedback.comment")).isEqualTo("İyiydi");
        assertThat((Integer) read(gecmis, "$.interviews.content[0].receivedFeedback.technical")).isEqualTo(4);

        assertThat((List<String>) read(gecmis, "$.studySessions.content[*].title"))
                .containsExactly("Süren", "Kısa 2026-12-03", "Kısa 2026-12-02", "Ders");
        assertThat((List<String>) read(gecmis, "$.studySessions.content[*].roomName"))
                .containsOnly("Çalışma " + sahip.id());
        Map<String, Object> ilkDers = read(gecmis, "$.studySessions.content[3]");
        assertThat(ilkDers).containsEntry("joinedAt", "2026-12-01T10:00:00Z")
                .containsEntry("leftAt", "2026-12-01T10:35:00Z").containsEntry("focusMinutes", 20);
        // Süren oturum silme anına kadar sayılır.
        assertThat((Integer) read(gecmis, "$.studySessions.content[0].focusMinutes")).isEqualTo(10);
        assertThat(Instant.parse(read(gecmis, "$.studySessions.content[0].leftAt")))
                .isBetween(once, Instant.now());
        // 1200 + 90 + 90 sn ve süren oturumun 600 sn'si.
        assertThat((Integer) read(gecmis, "$.totalFocusMinutes")).isEqualTo(33);

        assertThat(satirlar("SELECT COUNT(*) FROM interview_sessions WHERE id = ?", yarim)).isZero();
        assertThat(satirlar("SELECT COUNT(*) FROM interview_sessions WHERE id = ? AND room_id IS NULL "
                + "AND room_name = ?", biten, "Mülakat " + sahip.id())).isOne();
        assertThat(satirlar("SELECT COUNT(*) FROM interview_feedbacks WHERE session_id = ?", biten)).isEqualTo(2);
        for (String tablo : List.of("messages", "video_queue_items", "room_invites", "room_memberships")) {
            assertThat(satirlar("SELECT COUNT(*) FROM " + tablo + " WHERE room_id IN (?, ?)", mulakatOdasi, izleme))
                    .as(tablo).isZero();
        }
        // Kişi ve oturum başına tek satır; planlanmış oturumun katılımı silinir.
        assertThat(satirlar("SELECT COUNT(*) FROM study_participants WHERE user_id = ?", uye.id())).isEqualTo(4);
        assertThat(satirlar("SELECT COUNT(*) FROM study_participants WHERE user_id = ? AND session_id IS NULL "
                + "AND left_at IS NOT NULL", uye.id())).isEqualTo(4);
        assertThat((Integer) read(gecmis(sahip), "$.studySessions.totalElements")).isZero();
    }

    @Test
    void sessionWithoutRoom_isOnlyHistory() {
        Long biten = tamamlanmisMulakat("Java");
        geriBildirim(biten, sahip, 4, "İyiydi");
        String yol = MULAKATLAR + "/" + biten;
        String geriBildirimYolu = yol + "/feedback";
        long kayit = ((Number) read(send(GET, sahip, geriBildirimYolu, null), "$[0].id")).longValue();

        assertThat(send(DELETE, sahip, "/api/rooms/" + mulakatOdasi, null)).hasStatus(HttpStatus.NO_CONTENT);

        String put = "{\"roomId\": " + mulakatOdasi + ", \"interviewerId\": " + sahip.id() + ", \"candidateId\": "
                + uye.id() + ", \"topic\": \"Java\", \"category\": \"TECHNICAL\", \"questionRound1\": \"Soru?\", "
                + "\"status\": \"COMPLETED\", \"scheduledAt\": \"2027-01-05T10:00:00Z\"}";
        String puanlar = "{\"technical\": 4, \"communication\": 4, \"problemSolving\": 4}";
        for (MvcTestResult sonuc : List.of(
                send(GET, sahip, yol, null),
                send(PUT, sahip, yol, put),
                send(PATCH, sahip, yol, "{\"topic\": \"Yeni\"}"),
                send(DELETE, sahip, yol, null),
                send(GET, sahip, geriBildirimYolu, null),
                send(GET, sahip, geriBildirimYolu + "/" + kayit, null),
                send(POST, uye, geriBildirimYolu, puanlar),
                send(PUT, sahip, geriBildirimYolu + "/" + kayit, puanlar),
                send(POST, sahip, yol + "/coach-suggestions", "{\"level\": \"BEGINNER\"}"))) {
            assertThat(sonuc).hasStatus(HttpStatus.NOT_FOUND);
        }
        MvcTestResult liste = send(GET, sahip, MULAKATLAR + "?size=100", null);
        assertThat(liste).hasStatus(HttpStatus.OK);
        assertThat((Integer) read(liste, "$.totalElements")).isZero();
    }

    @Test
    void history_usesTheCurrentNameOfAnExistingRoom_andCountsARunningSessionUpToNow() {
        Long biten = tamamlanmisMulakat("Java");
        mulakat("Yarım");
        Long planli = oturum(calismaOdasi, "Planlı");
        assertThat(send(POST, uye, katilimcilar(planli), null)).hasStatus(HttpStatus.CREATED);
        assertThat((Integer) read(gecmis(uye), "$.studySessions.totalElements")).isZero();
        assertThat(send(DELETE, uye, katilimcilar(planli) + "/" + uye.id(), null)).hasStatus(HttpStatus.NO_CONTENT);

        Long calisan = oturum(calismaOdasi, "Süren");
        baslat(calisan);
        assertThat(send(POST, uye, katilimcilar(calisan), null)).hasStatus(HttpStatus.CREATED);
        veritabani.update("UPDATE study_sessions SET started_at = started_at - INTERVAL 10 MINUTE WHERE id = ?",
                calisan);
        veritabani.update("UPDATE study_participants SET joined_at = joined_at - INTERVAL 10 MINUTE "
                + "WHERE session_id = ?", calisan);
        assertThat(send(PATCH, sahip, "/api/rooms/" + mulakatOdasi, "{\"name\": \"Yeni ad\"}"))
                .hasStatus(HttpStatus.OK);
        // Odadan ayrılan da kendi geçmişini görür.
        assertThat(send(DELETE, uye, "/api/rooms/" + mulakatOdasi + "/members/" + uye.id(), null))
                .hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult gecmis = gecmis(uye);

        assertThat((Integer) read(gecmis, "$.interviews.totalElements")).isEqualTo(1);
        assertThat((String) read(gecmis, "$.interviews.content[0].roomName")).isEqualTo("Yeni ad");
        assertThat((Object) read(gecmis, "$.interviews.content[0].givenFeedback")).isNull();
        assertThat((Object) read(gecmis, "$.interviews.content[0].receivedFeedback")).isNull();
        assertThat((Object) read(gecmis, "$.studySessions.content[0].leftAt")).isNull();
        assertThat((Integer) read(gecmis, "$.studySessions.content[0].focusMinutes")).isEqualTo(10);
        assertThat((Integer) read(gecmis, "$.totalFocusMinutes")).isEqualTo(10);
        assertThat((String) read(gecmis(sahip), "$.interviews.content[0].role")).isEqualTo("INTERVIEWER");
        assertThat((Integer) read(gecmis(users.create()), "$.interviews.totalElements")).isZero();
        assertThat(biten).isNotNull();
    }

    @Test
    void history_isPagedNewestFirst_withTheSameNumberOfQueries() {
        tamamlanmisMulakat("Bir");
        for (int gun = 1; gun <= 3; gun++) {
            Long ders = oturum(calismaOdasi, "Ders " + gun);
            bitmisYap(ders, "2026-12-0" + gun + " 10:00:00", "2026-12-0" + gun + " 11:55:00");
            katilim(ders, uye, "2026-12-0" + gun + " 10:00:00", "2026-12-0" + gun + " 10:25:00");
        }
        EntityManagerFactory fabrika = baglam.getBean(EntityManagerFactory.class);
        long azKayit = QueryCount.during(fabrika, () -> assertThat(gecmis(uye)).hasStatus(HttpStatus.OK));

        tamamlanmisMulakat("İki");
        Long baska = calismaOdasi("Başka");
        for (int gun = 4; gun <= 5; gun++) {
            Long ders = oturum(baska, "Ders " + gun);
            bitmisYap(ders, "2026-12-0" + gun + " 10:00:00", "2026-12-0" + gun + " 11:55:00");
            katilim(ders, uye, "2026-12-0" + gun + " 10:00:00", "2026-12-0" + gun + " 10:25:00");
        }

        assertThat(QueryCount.during(fabrika, () -> assertThat(gecmis(uye)).hasStatus(HttpStatus.OK)))
                .isEqualTo(azKayit);
        MvcTestResult ikinci = send(GET, uye, GECMIS + "?page=1&size=2", null);
        assertThat((List<String>) read(ikinci, "$.studySessions.content[*].title"))
                .containsExactly("Ders 3", "Ders 2");
        assertThat((Integer) read(ikinci, "$.studySessions.totalElements")).isEqualTo(5);
        assertThat((Integer) read(ikinci, "$.studySessions.totalPages")).isEqualTo(3);
        assertThat((Integer) read(ikinci, "$.interviews.totalElements")).isEqualTo(2);
        assertThat((List<Object>) read(ikinci, "$.interviews.content")).isEmpty();
        assertThat((Integer) read(ikinci, "$.totalFocusMinutes")).isEqualTo(125);
        // Aynı zamanlı iki mülakatta son ölçüt numaradır.
        assertThat((List<String>) read(gecmis(uye), "$.interviews.content[*].topic")).containsExactly("İki", "Bir");
        assertThat(send(GET, uye, GECMIS + "?size=101", null)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(GET, uye, GECMIS + "?page=-1", null)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void deletion_isAtomic() {
        Long biten = tamamlanmisMulakat("Java");
        Long yarim = mulakat("Yarım");
        Long calisan = oturum(calismaOdasi, "Süren");
        baslat(calisan);
        assertThat(send(POST, uye, katilimcilar(calisan), null)).hasStatus(HttpStatus.CREATED);
        doThrow(new IllegalStateException("deneme hatası")).when(odaDeposu).delete(any());

        for (Long oda : List.of(calismaOdasi, mulakatOdasi)) {
            assertThatThrownBy(() -> baglam.getBean(RoomDeletionService.class).delete(oda))
                    .hasMessageContaining("deneme hatası");
        }

        assertThat(satirlar("SELECT COUNT(*) FROM interview_sessions WHERE id IN (?, ?) AND room_id = ? "
                + "AND room_name IS NULL", biten, yarim, mulakatOdasi)).isEqualTo(2);
        assertThat(satirlar("SELECT COUNT(*) FROM study_participants WHERE session_id = ? AND left_at IS NULL "
                + "AND room_name IS NULL AND focus_seconds IS NULL", calisan)).isOne();
        assertThat((String) read(send(GET, sahip, "/api/study-sessions/" + calisan, null), "$.status"))
                .isEqualTo("RUNNING");
    }

    private Long calismaOdasi(String ad) {
        Long oda = rooms.create(ad, sahip, RoomType.STUDY, RoomVisibility.PUBLIC, 10, Instant.now());
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        return oda;
    }

    private Long mulakat(String konu) {
        MvcTestResult yeni = send(POST, sahip, MULAKATLAR, "{\"roomId\": " + mulakatOdasi + ", \"interviewerId\": "
                + sahip.id() + ", \"candidateId\": " + uye.id() + ", \"topic\": \"" + konu + "\", "
                + "\"category\": \"TECHNICAL\", \"scheduledAt\": \"2027-01-05T10:00:00Z\"}");
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        return ((Number) read(yeni, "$.id")).longValue();
    }

    private Long tamamlanmisMulakat(String konu) {
        Long id = mulakat(konu);
        ilerlet(id, sahip, "ROUND_1");
        ilerlet(id, sahip, "ROUND_2");
        ilerlet(id, uye, "COMPLETED");
        return id;
    }

    private void ilerlet(Long id, TestUser yapan, String durum) {
        assertThat(send(PATCH, yapan, MULAKATLAR + "/" + id, "{\"status\": \"" + durum + "\"}"))
                .hasStatus(HttpStatus.OK);
    }

    private void geriBildirim(Long id, TestUser yazan, int puan, String yorum) {
        assertThat(send(POST, yazan, MULAKATLAR + "/" + id + "/feedback", "{\"technical\": " + puan
                + ", \"communication\": 4, \"problemSolving\": 4, \"comment\": \"" + yorum + "\"}"))
                .hasStatus(HttpStatus.CREATED);
    }

    private Long oturum(Long oda, String baslik) {
        MvcTestResult yeni = send(POST, sahip, "/api/study-sessions",
                "{\"title\": \"" + baslik + "\", \"roomId\": " + oda + ", \"rounds\": 4}");
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        return ((Number) read(yeni, "$.id")).longValue();
    }

    private void baslat(Long oturum) {
        assertThat(send(PATCH, sahip, "/api/study-sessions/" + oturum, "{\"status\": \"RUNNING\"}"))
                .hasStatus(HttpStatus.OK);
    }

    private void bitmisYap(Long oturum, String baslangic, String bitis) {
        veritabani.update("UPDATE study_sessions SET status = 'FINISHED', started_at = ?, finished_at = ? "
                + "WHERE id = ?", baslangic, bitis, oturum);
    }

    private void katilim(Long oturum, TestUser kisi, String katilis, String ayrilis) {
        veritabani.update("INSERT INTO study_participants (session_id, user_id, joined_at, left_at) "
                + "VALUES (?, ?, ?, ?)", oturum, kisi.id(), katilis, ayrilis);
    }

    private MvcTestResult gecmis(TestUser kisi) {
        MvcTestResult sonuc = send(GET, kisi, GECMIS, null);
        assertThat(sonuc).hasStatus(HttpStatus.OK);
        return sonuc;
    }

    private int satirlar(String sorgu, Object... degerler) {
        return veritabani.queryForObject(sorgu, Integer.class, degerler);
    }

    private static String katilimcilar(Long oturum) {
        return "/api/study-sessions/" + oturum + "/participants";
    }
}
