package com.roommates.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestUsers.TestUser;

/** Mülakat geri bildirimi: yalnız veren ve alan görür (MUL-07, MUL-08). */
class FeedbackIT extends AbstractIT {
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");
    private static final String GOVDE =
            "{\"technical\": 4, \"communication\": 5, \"problemSolving\": 3, \"comment\": \"İyiydi\"}";

    private JdbcTemplate veritabani;
    private TestUser mulakatci;
    private TestUser aday;
    private Long oda;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        mulakatci = users.create();
        aday = users.create();
        oda = rooms.create("Mülakat Odası", mulakatci, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 5, ESKI);
        rooms.addMember(oda, aday, RoomRole.MEMBER);
    }

    @Test
    void bothParticipants_giveAndReadFeedback() {
        Long oturum = tamamlanmisOturum();
        rooms.setLastActivity(oda, ESKI);

        MvcTestResult ilk = send(POST, mulakatci, yol(oturum), GOVDE);

        assertThat(ilk).hasStatus(HttpStatus.CREATED);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);
        Long ilkId = id(ilk);
        assertThat(ilk.getResponse().getHeader("Location")).endsWith(yol(oturum) + "/" + ilkId);
        assertThat((Integer) read(ilk, "$.sessionId")).isEqualTo(oturum.intValue());
        assertThat((Integer) read(ilk, "$.authorId")).isEqualTo(mulakatci.id().intValue());
        assertThat((Integer) read(ilk, "$.receiverId")).isEqualTo(aday.id().intValue());
        assertThat((String) read(ilk, "$.authorName")).isNotBlank();
        assertThat((String) read(ilk, "$.receiverName")).isNotBlank();
        assertThat((Integer) read(ilk, "$.technical")).isEqualTo(4);
        assertThat((Integer) read(ilk, "$.communication")).isEqualTo(5);
        assertThat((Integer) read(ilk, "$.problemSolving")).isEqualTo(3);
        assertThat((String) read(ilk, "$.comment")).isEqualTo("İyiydi");
        assertThat((String) read(ilk, "$.createdAt")).isNotBlank();
        assertThat((Object) read(ilk, "$.editedAt")).isNull();

        // Alan okur ama değiştiremez.
        MvcTestResult okunan = send(GET, aday, yol(oturum) + "/" + ilkId, null);
        assertThat(okunan).hasStatus(HttpStatus.OK);
        assertThat((String) read(okunan, "$.createdAt")).isEqualTo(read(ilk, "$.createdAt"));
        assertThat(send(PUT, aday, yol(oturum) + "/" + ilkId, GOVDE)).hasStatus(HttpStatus.FORBIDDEN);

        MvcTestResult ikinci = send(POST, aday, yol(oturum), "{\"technical\": 1, \"communication\": 2, "
                + "\"problemSolving\": 3, \"receiverId\": " + aday.id() + ", \"id\": " + ilkId + "}");
        assertThat(ikinci).hasStatus(HttpStatus.CREATED);
        assertThat(id(ikinci)).isNotEqualTo(ilkId);
        assertThat((Integer) read(ikinci, "$.receiverId")).isEqualTo(mulakatci.id().intValue());
        assertThat((Object) read(ikinci, "$.comment")).isNull();

        for (TestUser kisi : List.of(mulakatci, aday)) {
            MvcTestResult liste = send(GET, kisi, yol(oturum), null);
            assertThat(liste).hasStatus(HttpStatus.OK);
            assertThat((List<Integer>) read(liste, "$[*].id"))
                    .containsExactly(ilkId.intValue(), id(ikinci).intValue());
        }
    }

    /** Odanın sahibi, moderatörü, üçüncü üye, dışarıdaki biri ve platform yöneticisi hiçbir şey göremez. */
    @Test
    void everybodyElse_isForbidden() {
        TestUser sahip = users.create();
        oda = rooms.create("Sahipli", sahip, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 10, ESKI);
        rooms.addMember(oda, mulakatci, RoomRole.MEMBER);
        rooms.addMember(oda, aday, RoomRole.MEMBER);
        TestUser moderator = users.create();
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);
        TestUser uye = users.create();
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        Long oturum = tamamlanmisOturum();
        Long geriBildirim = id(send(POST, mulakatci, yol(oturum), GOVDE));

        for (TestUser yabanci : List.of(sahip, moderator, uye, users.create(), users.admin())) {
            assertThat(send(GET, yabanci, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, yol(oturum) + "/" + geriBildirim, null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(POST, yabanci, yol(oturum), GOVDE)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PUT, yabanci, yol(oturum) + "/" + geriBildirim, GOVDE)).hasStatus(HttpStatus.FORBIDDEN);
            // Yetki, alt kayıttan önce denetlenir.
            assertThat(send(GET, yabanci, yol(oturum) + "/999999999", null)).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Test
    void participantWhoLeftTheRoom_isForbidden() {
        Long oturum = tamamlanmisOturum();
        Long geriBildirim = id(send(POST, aday, yol(oturum), GOVDE));
        rooms.removeMember(oda, aday);

        assertThat(send(GET, aday, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(GET, aday, yol(oturum) + "/" + geriBildirim, null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(PUT, aday, yol(oturum) + "/" + geriBildirim, GOVDE)).hasStatus(HttpStatus.FORBIDDEN);
        // Diğeri ayrılana da geri bildirim bırakabilir ve aldığını okur.
        assertThat(send(POST, mulakatci, yol(oturum), GOVDE)).hasStatus(HttpStatus.CREATED);
        assertThat(send(GET, mulakatci, yol(oturum) + "/" + geriBildirim, null)).hasStatus(HttpStatus.OK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SCHEDULED", "ROUND_1", "ROUND_2"})
    void feedback_needsACompletedSession(String durum) {
        Long oturum = oturum();
        ilerlet(oturum, InterviewStatus.valueOf(durum));

        for (TestUser katilimci : List.of(mulakatci, aday)) {
            MvcTestResult deneme = send(POST, katilimci, yol(oturum), GOVDE);
            assertThat(deneme).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat((String) read(deneme, "$.message"))
                    .isEqualTo("Geri bildirim yalnız tamamlanmış mülakata bırakılabilir");
            assertThat((List<?>) read(send(GET, katilimci, yol(oturum), null), "$")).isEmpty();
        }
    }

    @Test
    void secondFeedback_isAConflict() {
        Long oturum = tamamlanmisOturum();
        assertThat(send(POST, aday, yol(oturum), GOVDE)).hasStatus(HttpStatus.CREATED);

        assertThat(send(POST, aday, yol(oturum), GOVDE)).hasStatus(HttpStatus.CONFLICT);
        assertThat(satirSayisi(oturum)).isEqualTo(1);
    }

    @Test
    void twoParallelRequests_leaveOneFeedback() throws Exception {
        Long oturum = tamamlanmisOturum();
        CyclicBarrier kapi = new CyclicBarrier(2);
        List<CompletableFuture<Integer>> istekler = Stream.of(1, 2)
                .map(i -> CompletableFuture.supplyAsync(() -> {
                    try {
                        kapi.await(10, TimeUnit.SECONDS);
                    } catch (Exception hata) {
                        throw new IllegalStateException(hata);
                    }
                    return send(POST, aday, yol(oturum), GOVDE).getResponse().getStatus();
                }))
                .toList();

        assertThat(List.of(istekler.get(0).get(30, TimeUnit.SECONDS), istekler.get(1).get(30, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(satirSayisi(oturum)).isEqualTo(1);
    }

    /** Sınırın iki yanı; tam 24 saat {@link FeedbackServiceTest}'te sabit saatle sınanır. */
    @Test
    void author_editsForADay() {
        Long oturum = tamamlanmisOturum();
        String hedef = yol(oturum) + "/" + id(send(POST, aday, yol(oturum), GOVDE));
        String yeni = "{\"technical\": 2, \"communication\": 2, \"problemSolving\": 2}";
        eskit(oturum, 23 * 60);
        rooms.setLastActivity(oda, ESKI);

        MvcTestResult duzenlenen = send(PUT, aday, hedef, yeni);

        assertThat(duzenlenen).hasStatus(HttpStatus.OK);
        assertThat((Integer) read(duzenlenen, "$.technical")).isEqualTo(2);
        assertThat((Object) read(duzenlenen, "$.comment")).isNull();
        assertThat((String) read(duzenlenen, "$.editedAt")).isNotBlank();
        // Düzenleme ODA-08'in kapalı listesinde yoktur.
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);

        eskit(oturum, 24 * 60 + 1);
        MvcTestResult gec = send(PUT, aday, hedef, GOVDE);
        assertThat(gec).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) read(gec, "$.message"))
                .isEqualTo("Geri bildirim yalnız gönderildikten sonraki 24 saat içinde düzenlenebilir");
        assertThat((Integer) read(send(GET, aday, hedef, null), "$.technical")).isEqualTo(2);
    }

    @Test
    void missingSessionAndFeedback_areNotFound() {
        Long oturum = tamamlanmisOturum();
        Long baska = tamamlanmisOturum();
        Long baskasininki = id(send(POST, aday, yol(baska), GOVDE));

        for (TestUser kisi : List.of(aday, users.create())) {
            assertThat(send(GET, kisi, yol(999_999_999L), null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(POST, kisi, yol(999_999_999L), GOVDE)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(GET, kisi, yol(999_999_999L) + "/1", null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(PUT, kisi, yol(999_999_999L) + "/1", GOVDE)).hasStatus(HttpStatus.NOT_FOUND);
        }
        for (Long geriBildirim : List.of(999_999_999L, baskasininki)) {
            assertThat(send(GET, aday, yol(oturum) + "/" + geriBildirim, null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(PUT, aday, yol(oturum) + "/" + geriBildirim, GOVDE)).hasStatus(HttpStatus.NOT_FOUND);
        }
        // Silme ve kısmi güncelleme yoktur; beklenen uyarı konsola düşmez.
        try (var _ = new CapturedLogs("org.springframework.web.servlet.PageNotFound")) {
            assertThat(send(PATCH, aday, yol(baska) + "/" + baskasininki, GOVDE))
                    .hasStatus(HttpStatus.METHOD_NOT_ALLOWED);
            assertThat(send(DELETE, aday, yol(baska) + "/" + baskasininki, null))
                    .hasStatus(HttpStatus.METHOD_NOT_ALLOWED);
        }
    }

    @Test
    void withoutLogin_isUnauthorized() {
        assertThat(mvc.get().uri(yol(tamamlanmisOturum()))).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    static Stream<Arguments> sinirlar() {
        return Stream.of("POST", "PUT").flatMap(metot -> Stream.of("technical", "communication", "problemSolving")
                .flatMap(alan -> Stream.of(Arguments.of(metot, alan, "0", false), Arguments.of(metot, alan, "1", true),
                        Arguments.of(metot, alan, "5", true), Arguments.of(metot, alan, "6", false),
                        Arguments.of(metot, alan, "null", false))));
    }

    static Stream<Arguments> yorumSinirlari() {
        return Stream.of("POST", "PUT").flatMap(metot -> Stream.of(
                Arguments.of(metot, "comment", "\"\"", false), Arguments.of(metot, "comment", "\"   \"", false),
                Arguments.of(metot, "comment", "null", true),
                Arguments.of(metot, "comment", "\"" + "a".repeat(2000) + "\"", true),
                Arguments.of(metot, "comment", "\"" + "a".repeat(2001) + "\"", false)));
    }

    @ParameterizedTest(name = "{0} {1}={2} geçerli={3}")
    @MethodSource({"sinirlar", "yorumSinirlari"})
    void limit(String metot, String alan, String deger, boolean kabul) {
        Long oturum = tamamlanmisOturum();
        String hedef = yol(oturum);
        if (metot.equals("PUT")) {
            hedef += "/" + id(send(POST, aday, hedef, GOVDE));
        }
        // Aynı adlı son alan geçerlidir.
        String govde = GOVDE.substring(0, GOVDE.length() - 1) + ", \"" + alan + "\": " + deger + "}";

        MvcTestResult cevap = send(HttpMethod.valueOf(metot), aday, hedef, govde);

        if (kabul) {
            assertThat(cevap).hasStatus(metot.equals("POST") ? HttpStatus.CREATED : HttpStatus.OK);
        } else {
            assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(cevap).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly(alan);
        }
    }

    /** Tamamlanmış oturumun geri bildirimi oda silinince de durur (ODA-11). */
    @Test
    void roomDeletion_keepsFeedback() {
        Long oturum = tamamlanmisOturum();
        send(POST, aday, yol(oturum), GOVDE);

        assertThat(send(DELETE, mulakatci, "/api/rooms/" + oda, null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(satirSayisi(oturum)).isEqualTo(1);
    }

    private void eskit(Long oturum, int dakika) {
        veritabani.update("UPDATE interview_feedbacks SET created_at = "
                + "UTC_TIMESTAMP(6) - INTERVAL ? MINUTE WHERE session_id = ?", dakika, oturum);
    }

    private int satirSayisi(Long oturum) {
        return veritabani.queryForObject("SELECT COUNT(*) FROM interview_feedbacks WHERE session_id = ?",
                Integer.class, oturum);
    }

    private Long oturum() {
        MvcTestResult yeni = send(POST, mulakatci, "/api/interview-sessions", "{\"roomId\": " + oda
                + ", \"interviewerId\": " + mulakatci.id() + ", \"candidateId\": " + aday.id()
                + ", \"topic\": \"Java\", \"category\": \"TECHNICAL\", \"scheduledAt\": \"2027-01-10T10:00:00Z\"}");
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        return id(yeni);
    }

    private void ilerlet(Long oturum, InterviewStatus hedef) {
        for (InterviewStatus durum : InterviewStatus.values()) {
            if (durum.ordinal() == 0 || durum.ordinal() > hedef.ordinal()) {
                continue;
            }
            TestUser ilerleten = durum == InterviewStatus.COMPLETED ? aday : mulakatci;
            assertThat(send(PATCH, ilerleten, "/api/interview-sessions/" + oturum,
                    "{\"status\": \"" + durum + "\"}")).hasStatus(HttpStatus.OK);
        }
    }

    private Long tamamlanmisOturum() {
        Long oturum = oturum();
        ilerlet(oturum, InterviewStatus.COMPLETED);
        return oturum;
    }

    private Long id(MvcTestResult sonuc) {
        Integer id = read(sonuc, "$.id");
        return id.longValue();
    }

    private static String yol(Long oturum) {
        return "/api/interview-sessions/" + oturum + "/feedback";
    }
}
