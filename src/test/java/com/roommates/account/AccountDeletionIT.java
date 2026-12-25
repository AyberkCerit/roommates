package com.roommates.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.common.event.MemberRemoved;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;
import com.roommates.user.UserRepository;

/**
 * SRS HSP-10 tablosunun her satırı. Silinecek kişi kayıt ucundan, başka hiçbir metinde geçmeyen kullanıcı adı,
 * e-posta ve görünen adla açılır.
 */
@RecordApplicationEvents
@MockitoSpyBean(types = UserRepository.class)
class AccountDeletionIT extends AbstractIT {
    private static final String PAROLA = TestUsers.PASSWORD;
    private static final String SILINMIS = "Silinmiş kullanıcı";
    private static final String MULAKATLAR = "/api/interview-sessions";

    private ApplicationContext baglam;
    private JdbcTemplate veritabani;

    private String kullaniciAdi;
    private String eposta;
    private String gorunenAd;
    private TestUser giden;
    private TestUser kalan;

    private Long kendiOdasi;
    private Long baskasininOdasi;
    private Long calismaOdasi;
    private Long mulakatOdasi;
    private Long kendiMulakatOdasi;
    private Long bitenMulakat;
    private Long yarimMulakat;
    private String davetKodu;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        String ek = UUID.randomUUID().toString().substring(0, 8);
        kullaniciAdi = "giden." + ek;
        eposta = "posta-" + ek + "@gizli.example";
        gorunenAd = "Görünen " + ek;
        giden = kaydol();
        kalan = users.create();

        kendiOdasi = rooms.create(giden, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        rooms.addMember(kendiOdasi, kalan, RoomRole.MEMBER);
        yaz(kalan, kendiOdasi, "Kendi odasındaki mesaj");

        baskasininOdasi = rooms.create(kalan, RoomType.WATCH, RoomVisibility.PRIVATE, 5);
        rooms.addMember(baskasininOdasi, giden, RoomRole.MODERATOR);
        yaz(giden, baskasininOdasi, "Kalacak mesaj");
        assertThat(send(POST, giden, "/api/rooms/" + baskasininOdasi + "/videos",
                "{\"youtubeVideoId\": \"dQw4w9WgXcQ\", \"title\": \"Kalacak video\"}")).hasStatus(HttpStatus.CREATED);
        MvcTestResult davet = send(POST, giden, "/api/rooms/" + baskasininOdasi + "/invites", "{}");
        assertThat(davet).hasStatus(HttpStatus.CREATED);
        davetKodu = read(davet, "$.code");

        calismaOdasi = rooms.create(kalan, RoomType.STUDY, RoomVisibility.PUBLIC, 10);
        rooms.addMember(calismaOdasi, giden, RoomRole.MEMBER);
        Long biten = oturum(calismaOdasi);
        katil(giden, biten);
        durum(biten, "RUNNING");
        durum(biten, "FINISHED");
        Long suren = oturum(calismaOdasi);
        durum(suren, "RUNNING");
        katil(giden, suren);

        mulakatOdasi = mulakatOdasi(kalan, giden);
        bitenMulakat = mulakat(mulakatOdasi, kalan, giden, kalan);
        tamamla(bitenMulakat, giden, kalan);
        geriBildirim(bitenMulakat, giden, "Verilen");
        geriBildirim(bitenMulakat, kalan, "Alınan");
        yarimMulakat = mulakat(mulakatOdasi, kalan, giden, kalan);

        kendiMulakatOdasi = mulakatOdasi(giden, kalan);
        Long kendiOdasindaki = mulakat(kendiMulakatOdasi, giden, kalan, giden);
        tamamla(kendiOdasindaki, kalan, giden);
    }

    @Test
    void ownedRooms_areDeletedWithTheirContent_andFinishedWorkStays() {
        sil();

        for (Long oda : List.of(kendiOdasi, kendiMulakatOdasi)) {
            assertThat(send(GET, kalan, "/api/rooms/" + oda, null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(say("SELECT COUNT(*) FROM messages WHERE room_id = ?", oda)).isZero();
        }
        MvcTestResult gecmis = send(GET, kalan, "/api/me/history", null);
        assertThat((List<String>) read(gecmis, "$.interviews.content[*].otherName")).containsExactly(SILINMIS,
                SILINMIS);
    }

    /** Silinen odadan geçmişe kalan mülakat ve katılım hesabın silinmesini engellemez. */
    @Test
    void historyFromADeletedRoom_doesNotBlockTheDeletion() {
        for (Long oda : List.of(mulakatOdasi, calismaOdasi)) {
            assertThat(send(DELETE, kalan, "/api/rooms/" + oda, null)).hasStatus(HttpStatus.NO_CONTENT);
        }

        sil();

        assertThat(say("SELECT COUNT(*) FROM study_participants WHERE user_id = ?", giden.id())).isZero();
        assertThat(kisiselVerininGectigiSutunlar()).isEmpty();
    }

    @Test
    void membershipsElsewhere_areRemoved() {
        sil();

        assertThat(say("SELECT COUNT(*) FROM room_memberships WHERE user_id = ?", giden.id())).isZero();
        MvcTestResult oda = send(GET, kalan, "/api/rooms/" + baskasininOdasi, null);
        assertThat((Integer) read(oda, "$.memberCount")).isEqualTo(1);
    }

    @Test
    void messages_stayWithADeletedAuthor() {
        sil();

        MvcTestResult mesajlar = send(GET, kalan, "/api/rooms/" + baskasininOdasi + "/messages", null);
        Map<String, Object> mesaj = read(mesajlar, "$.content[0]");
        assertThat(mesaj).containsEntry("content", "Kalacak mesaj").containsEntry("authorName", SILINMIS)
                .containsEntry("authorId", null);
    }

    @Test
    void videos_stayWithoutTheirAdder() {
        sil();

        MvcTestResult videolar = send(GET, kalan, "/api/rooms/" + baskasininOdasi + "/videos", null);
        assertThat(videolar).hasStatus(HttpStatus.OK);
        assertThat((List<String>) read(videolar, "$[*].title")).containsExactly("Kalacak video");
        assertThat((String) read(videolar, "$[0].addedByUsername")).isEqualTo(SILINMIS);
        assertThat(say("SELECT COUNT(*) FROM video_queue_items WHERE room_id = ? AND added_by_id IS NULL",
                baskasininOdasi)).isOne();
    }

    @Test
    void invitesTheyProduced_areRevoked() {
        sil();

        assertThat(say("SELECT COUNT(*) FROM room_invites WHERE room_id = ? AND revoked = 1 "
                + "AND created_by_id IS NULL", baskasininOdasi)).isOne();
        assertThat(send(POST, users.create(), "/api/rooms/" + baskasininOdasi + "/members",
                "{\"inviteCode\": \"" + davetKodu + "\"}")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void studyParticipations_areDeleted() {
        assertThat(say("SELECT COUNT(*) FROM study_participants WHERE user_id = ?", giden.id())).isEqualTo(2);

        sil();

        assertThat(say("SELECT COUNT(*) FROM study_participants WHERE user_id = ?", giden.id())).isZero();
    }

    @Test
    void interviews_stayWithADeletedParticipant_andNobodyActsInTheirPlace() {
        sil();

        for (Long id : List.of(bitenMulakat, yarimMulakat)) {
            MvcTestResult mulakat = send(GET, kalan, MULAKATLAR + "/" + id, null);
            assertThat(mulakat).hasStatus(HttpStatus.OK);
            assertThat((Object) read(mulakat, "$.interviewerId")).isNull();
            assertThat((String) read(mulakat, "$.interviewerUsername")).isEqualTo(SILINMIS);
            assertThat((String) read(mulakat, "$.candidateUsername")).isEqualTo(kalan.username());
        }
        MvcTestResult liste = send(GET, kalan, MULAKATLAR + "?roomId=" + mulakatOdasi, null);
        assertThat((Integer) read(liste, "$.totalElements")).isEqualTo(2);
        assertThat((List<Object>) read(liste, "$.content")).hasSize(2);

        String yarim = MULAKATLAR + "/" + yarimMulakat;
        assertThat(send(PATCH, kalan, yarim, "{\"status\": \"ROUND_1\"}")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(PATCH, kalan, yarim, "{\"interviewerId\": " + kalan.id() + "}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(POST, kalan, yarim + "/coach-suggestions", "{\"level\": \"BEGINNER\"}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(PATCH, kalan, yarim, "{\"topic\": \"Yeni konu\"}")).hasStatus(HttpStatus.OK);
        assertThat(send(DELETE, kalan, yarim, null)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void feedback_staysWithTheDeletedSideEmpty() {
        sil();

        MvcTestResult liste = send(GET, kalan, MULAKATLAR + "/" + bitenMulakat + "/feedback", null);
        assertThat((List<String>) read(liste, "$[*].comment")).containsExactly("Verilen", "Alınan");
        assertThat((Object) read(liste, "$[0].authorId")).isNull();
        assertThat((String) read(liste, "$[0].authorName")).isEqualTo(SILINMIS);
        assertThat((Object) read(liste, "$[1].receiverId")).isNull();
        assertThat((String) read(liste, "$[1].receiverName")).isEqualTo(SILINMIS);
    }

    @Test
    void personalData_isInNoTextColumnOfAnyTable() {
        assertThat(kisiselVerininGectigiSutunlar()).isNotEmpty();

        sil();

        assertThat(kisiselVerininGectigiSutunlar()).isEmpty();
        assertThat(say("SELECT COUNT(*) FROM users WHERE id = ?", giden.id())).isZero();
        assertThat(say("SELECT COUNT(*) FROM user_roles WHERE user_id = ?", giden.id())).isZero();
    }

    @Test
    void oldToken_isRejected_alsoAfterSomebodyTakesTheSameName() {
        sil();
        assertThat(send(GET, giden, "/api/me", null)).hasStatus(HttpStatus.UNAUTHORIZED);

        TestUser yeni = kaydol();

        assertThat(yeni.id()).isNotEqualTo(giden.id());
        assertThat(send(GET, giden, "/api/me", null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat((Integer) read(send(GET, yeni, "/api/me/history", null), "$.interviews.totalElements")).isZero();
    }

    @Test
    void rooms_learnOfTheDeletionOnce(ApplicationEvents olaylar) {
        long once = olaylar.stream(RoomEvent.class).count();

        sil();

        List<RoomEvent> yeni = olaylar.stream(RoomEvent.class).skip(once)
                .filter(olay -> olay.type() == RoomEventType.ROOM_DELETED
                        || olay.type() == RoomEventType.MEMBER_REMOVED)
                .toList();
        assertThat(yeni.stream().filter(olay -> olay.type() == RoomEventType.ROOM_DELETED).map(RoomEvent::roomId))
                .containsExactly(kendiOdasi, kendiMulakatOdasi);
        assertThat(yeni.stream().filter(olay -> olay.type() == RoomEventType.MEMBER_REMOVED))
                .extracting(RoomEvent::roomId, RoomEvent::payload)
                .containsExactlyElementsOf(List.of(baskasininOdasi, calismaOdasi, mulakatOdasi).stream()
                        .map(oda -> org.assertj.core.api.Assertions.tuple(oda,
                                (Object) new MemberRemoved(giden.id(), MemberRemoved.Reason.ACCOUNT_DELETED)))
                        .toList());
    }

    @Test
    void wrongOrMissingPassword_changesNothing() {
        assertThat(send(DELETE, giden, "/api/me", "{\"password\": \"yanlis-parola\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(DELETE, giden, "/api/me", "{\"password\": \" \"}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(DELETE, giden, "/api/me", "{}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(DELETE, giden, "/api/me", null)).hasStatus(HttpStatus.BAD_REQUEST);

        hicbirSeyDegismedi();
    }

    /** Son adım hata verirse önceki adımların hiçbiri kalmaz. */
    @Test
    void deletion_isAtomic() {
        doThrow(new IllegalStateException("deneme hatası")).when(baglam.getBean(UserRepository.class)).delete(any());

        assertThat(send(DELETE, giden, "/api/me", govde())).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);

        hicbirSeyDegismedi();
    }

    @Test
    void adminDeletion_followsTheSameRules_withoutAPassword() {
        assertThat(send(DELETE, users.admin(), "/api/users/" + giden.id(), null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(kisiselVerininGectigiSutunlar()).isEmpty();
        assertThat(say("SELECT COUNT(*) FROM rooms WHERE id IN (?, ?)", kendiOdasi, kendiMulakatOdasi)).isZero();
        assertThat(say("SELECT COUNT(*) FROM room_invites WHERE room_id = ? AND revoked = 1", baskasininOdasi))
                .isOne();
        assertThat(send(DELETE, users.admin(), "/api/users/" + giden.id(), null)).hasStatus(HttpStatus.NOT_FOUND);
    }

    // Yarış testleri yönetici ucunu kullanır: kendi hesabını silmede önce yavaş parola doğrulaması çalışır ve diğer
    // istek silme başlamadan biter.

    /** Engellenen kişinin üyeliği gitmiş, katılım satırı odada kalmıştır: o odanın silinmesiyle yarışır. */
    @Test
    void parallelRoomDeletion_neverDeadlocks() throws Exception {
        TestUser yonetici = users.admin();
        for (int tur = 0; tur < 12; tur++) {
            TestUser kisi = users.create();
            Long uyeOldugu = rooms.create(kalan, RoomType.STUDY, RoomVisibility.PUBLIC, 10);
            rooms.addMember(uyeOldugu, kisi, RoomRole.MEMBER);
            Long engellendigi = rooms.create(kalan, RoomType.STUDY, RoomVisibility.PUBLIC, 10);
            rooms.addMember(engellendigi, kisi, RoomRole.MEMBER);
            Long ders = oturum(engellendigi);
            durum(ders, "RUNNING");
            katil(kisi, ders);
            assertThat(send(DELETE, kalan, "/api/rooms/" + engellendigi + "/members/" + kisi.id(), null))
                    .hasStatus(HttpStatus.NO_CONTENT);
            Long silinecek = tur % 3 == 2 ? uyeOldugu : engellendigi;

            assertThat(birlikte(() -> yoneticiSiler(yonetici, kisi),
                    () -> send(DELETE, kalan, "/api/rooms/" + silinecek, null)))
                    .containsExactly(204, 204);
        }
    }

    @Test
    void parallelFeedback_succeeds_alsoAfterTheDeletedPersonLeftTheRoom() throws Exception {
        TestUser yonetici = users.admin();
        for (int tur = 0; tur < 12; tur++) {
            TestUser kisi = users.create();
            Long oda = mulakatOdasi(kalan, kisi);
            Long biten = mulakat(oda, kalan, kalan, kisi);
            tamamla(biten, kalan, kisi);
            if (tur % 2 == 0) {
                assertThat(send(DELETE, kisi, "/api/rooms/" + oda + "/members/" + kisi.id(), null))
                        .hasStatus(HttpStatus.NO_CONTENT);
            }

            assertThat(birlikte(() -> yoneticiSiler(yonetici, kisi),
                    () -> send(POST, kalan, MULAKATLAR + "/" + biten + "/feedback",
                            "{\"technical\": 4, \"communication\": 4, \"problemSolving\": 4}")))
                    .containsExactly(204, 201);
        }
    }

    @Test
    void parallelJoinAndRoundStep_neverFailWithAServerError() throws Exception {
        TestUser yonetici = users.admin();
        for (int tur = 0; tur < 8; tur++) {
            Long yeniOda = rooms.create(kalan, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
            TestUser katilan = users.create();
            List<Integer> katilmali = birlikte(() -> yoneticiSiler(yonetici, katilan),
                    () -> send(POST, katilan, "/api/rooms/" + yeniOda + "/members", null));
            assertThat(katilmali.get(0)).isIn(204, 409);
            assertThat(katilmali.get(1)).isIn(201, 401, 404, 409);

            TestUser aday = users.create();
            Long adayOdasi = mulakatOdasi(kalan, aday);
            Long adimli = mulakat(adayOdasi, kalan, kalan, aday);
            assertThat(birlikte(() -> yoneticiSiler(yonetici, aday),
                    () -> send(PATCH, kalan, MULAKATLAR + "/" + adimli, "{\"status\": \"ROUND_1\"}")))
                    // Silme önce biterse o turun mülakatçısı olan açan kişi ilerletmeye devam eder.
                    .containsExactly(204, 200);
        }
    }

    /** İki sahip birbirinin odasının üyesidir; aynı anda silinirler. */
    @Test
    void parallelDeletionOfTwoOwners_succeeds() throws Exception {
        TestUser yonetici = users.admin();
        for (int tur = 0; tur < 12; tur++) {
            TestUser biri = users.create();
            TestUser digeri = users.create();
            Long birininOdasi = rooms.create(biri, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
            Long digerininOdasi = rooms.create(digeri, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
            rooms.addMember(birininOdasi, digeri, RoomRole.MEMBER);
            rooms.addMember(digerininOdasi, biri, RoomRole.MEMBER);

            assertThat(birlikte(() -> yoneticiSiler(yonetici, biri), () -> yoneticiSiler(yonetici, digeri)))
                    .containsExactly(204, 204);

            assertThat(say("SELECT COUNT(*) FROM users WHERE id IN (?, ?)", biri.id(), digeri.id())).isZero();
            assertThat(say("SELECT COUNT(*) FROM rooms WHERE id IN (?, ?)", birininOdasi, digerininOdasi)).isZero();
        }
    }

    /** Kendi satırını değiştiren istek, hesap silinirken sunucu hatası almaz. */
    @Test
    void parallelPasswordChange_neverFailsWithAServerError() throws Exception {
        TestUser yonetici = users.admin();
        String yeniParola = "{\"currentPassword\": \"" + PAROLA + "\", \"newPassword\": \"Yeni.2026!\"}";
        for (int tur = 0; tur < 12; tur++) {
            TestUser kisi = users.create();
            boolean kendisi = tur % 2 == 0;

            List<Integer> durumlar = birlikte(
                    () -> kendisi ? hesabiSil(kisi) : yoneticiSiler(yonetici, kisi),
                    () -> send(PUT, kisi, "/api/me/password", yeniParola));

            // Parola önce değişirse kendi silme isteği eski parolayla 400 alır.
            assertThat(durumlar.get(0)).isIn(204, 400, 409);
            assertThat(durumlar.get(1)).isIn(204, 401, 404, 409);
        }
    }

    /** Odasız ve iki kişisi de olmayan mülakata kimse ulaşamaz; geri bildirimiyle silinir. */
    @Test
    void interviewWithoutRoomAndPeople_isDeleted_butOneRemainingPersonKeepsIt() {
        assertThat(send(DELETE, kalan, "/api/rooms/" + mulakatOdasi, null)).hasStatus(HttpStatus.NO_CONTENT);

        sil();

        assertThat(say("SELECT COUNT(*) FROM interview_sessions WHERE id = ?", bitenMulakat)).isOne();
        assertThat(say("SELECT COUNT(*) FROM interview_feedbacks WHERE session_id = ?", bitenMulakat)).isEqualTo(2);

        assertThat(hesabiSil(kalan)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(say("SELECT COUNT(*) FROM interview_sessions WHERE id = ?", bitenMulakat)).isZero();
        assertThat(say("SELECT COUNT(*) FROM interview_feedbacks WHERE session_id = ?", bitenMulakat)).isZero();
    }

    @Test
    void roomDeletion_dropsCompletedInterviewsWhoseBothPeopleAreGone() {
        TestUser yonetici = users.admin();
        Long oda = mulakatOdasi(kalan, users.create());
        TestUser mulakatci = users.create();
        TestUser aday = users.create();
        veritabani.update("UPDATE rooms SET max_members = 5 WHERE id = ?", oda);
        rooms.addMember(oda, mulakatci, RoomRole.MEMBER);
        rooms.addMember(oda, aday, RoomRole.MEMBER);
        Long biten = mulakat(oda, mulakatci, mulakatci, aday);
        tamamla(biten, mulakatci, aday);
        geriBildirim(biten, aday, "Kimsesiz");
        for (TestUser kisi : List.of(mulakatci, aday)) {
            assertThat(yoneticiSiler(yonetici, kisi)).hasStatus(HttpStatus.NO_CONTENT);
        }
        // Odası duran oturum, kişileri gitse de kalır.
        assertThat(say("SELECT COUNT(*) FROM interview_sessions WHERE id = ?", biten)).isOne();

        assertThat(send(DELETE, kalan, "/api/rooms/" + oda, null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(say("SELECT COUNT(*) FROM interview_sessions WHERE id = ?", biten)).isZero();
        assertThat(say("SELECT COUNT(*) FROM interview_feedbacks WHERE session_id = ?", biten)).isZero();
    }

    @Test
    void parallelDeletionOfBothPeople_leavesNoOrphanInterview() throws Exception {
        TestUser yonetici = users.admin();
        for (int tur = 0; tur < 8; tur++) {
            TestUser biri = users.create();
            TestUser digeri = users.create();
            Long oda = mulakatOdasi(kalan, biri);
            veritabani.update("UPDATE rooms SET max_members = 5 WHERE id = ?", oda);
            rooms.addMember(oda, digeri, RoomRole.MEMBER);
            Long biten = mulakat(oda, biri, biri, digeri);
            tamamla(biten, biri, digeri);
            geriBildirim(biten, biri, "Birinden");
            geriBildirim(biten, digeri, "Diğerinden");
            assertThat(send(DELETE, kalan, "/api/rooms/" + oda, null)).hasStatus(HttpStatus.NO_CONTENT);

            List<Integer> durumlar = birlikte(() -> yoneticiSiler(yonetici, biri),
                    () -> yoneticiSiler(yonetici, digeri));

            // Oda artık yoktur, iki silmeyi sıraya sokan kilit de: geri bildirimlerin yabancı anahtar
            // basamakları ara sıra deadlock olur. Biri 409 alır ve yinelenir.
            assertThat(durumlar).containsAnyOf(204).allMatch(durum -> durum == 204 || durum == 409);
            List<TestUser> kisiler = List.of(biri, digeri);
            for (int i = 0; i < 2; i++) {
                if (durumlar.get(i) == 409) {
                    assertThat(yoneticiSiler(yonetici, kisiler.get(i))).hasStatus(HttpStatus.NO_CONTENT);
                }
            }
            assertThat(say("SELECT COUNT(*) FROM users WHERE id IN (?, ?)", biri.id(), digeri.id())).isZero();
            assertThat(say("SELECT COUNT(*) FROM interview_sessions WHERE id = ?", biten)).isZero();
            assertThat(say("SELECT COUNT(*) FROM interview_feedbacks WHERE session_id = ?", biten)).isZero();
        }
    }

    /** Ayrıldığı odada yalnız mesajı, videosu ve davet kodu kalan kişi: o odanın silinmesiyle yarışır. */
    @Test
    void parallelDeletionOfARoomHoldingOnlyTheirTraces_succeeds() throws Exception {
        TestUser yonetici = users.admin();
        for (int tur = 0; tur < 24; tur++) {
            TestUser kisi = users.create();
            Long oda = rooms.create(kalan, RoomType.WATCH, RoomVisibility.PRIVATE, 5);
            rooms.addMember(oda, kisi, RoomRole.MODERATOR);
            izBirak(kisi, oda);
            assertThat(send(DELETE, kisi, "/api/rooms/" + oda + "/members/" + kisi.id(), null))
                    .hasStatus(HttpStatus.NO_CONTENT);

            assertThat(birlikte(() -> yoneticiSiler(yonetici, kisi),
                    () -> send(DELETE, kalan, "/api/rooms/" + oda, null)))
                    .containsExactly(204, 204);
        }
    }

    /** Mesaj, video ve davet kodu: silme üçüne de dokunur. */
    private void izBirak(TestUser kisi, Long oda) {
        yaz(kisi, oda, "İz");
        assertThat(send(POST, kisi, "/api/rooms/" + oda + "/videos",
                "{\"youtubeVideoId\": \"dQw4w9WgXcQ\", \"title\": \"İz\"}")).hasStatus(HttpStatus.CREATED);
        assertThat(send(POST, kisi, "/api/rooms/" + oda + "/invites", "{}")).hasStatus(HttpStatus.CREATED);
    }

    private void hicbirSeyDegismedi() {
        assertThat(send(GET, giden, "/api/me", null)).hasStatus(HttpStatus.OK);
        assertThat(say("SELECT COUNT(*) FROM rooms WHERE id IN (?, ?)", kendiOdasi, kendiMulakatOdasi))
                .isEqualTo(2);
        assertThat(say("SELECT COUNT(*) FROM room_memberships WHERE user_id = ?", giden.id())).isEqualTo(5);
        assertThat(say("SELECT COUNT(*) FROM study_participants WHERE user_id = ?", giden.id())).isEqualTo(2);
        assertThat(say("SELECT COUNT(*) FROM room_invites WHERE room_id = ? AND revoked = 0 "
                + "AND created_by_id = ?", baskasininOdasi, giden.id())).isOne();
        assertThat(say("SELECT COUNT(*) FROM messages WHERE author_id = ?", giden.id())).isOne();
    }

    /** Veritabanının her metin sütununda kullanıcı adı, e-posta ve görünen ad aranır. */
    private List<String> kisiselVerininGectigiSutunlar() {
        List<Map<String, Object>> sutunlar = veritabani.queryForList("SELECT table_name AS tablo, column_name AS sutun "
                + "FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND data_type IN ('char', 'varchar', 'tinytext', 'text', 'mediumtext', 'longtext', 'json')");
        assertThat(sutunlar).hasSizeGreaterThan(15);
        List<String> gectigi = new ArrayList<>();
        for (Map<String, Object> satir : sutunlar) {
            String sutun = "`" + satir.get("tablo") + "`.`" + satir.get("sutun") + "`";
            for (String aranan : List.of(kullaniciAdi, eposta, gorunenAd)) {
                // Davet kodu gibi sütunların karşılaştırma kuralı farklıdır.
                if (say("SELECT COUNT(*) FROM `" + satir.get("tablo") + "` WHERE CONVERT(" + sutun
                                + " USING utf8mb4) COLLATE utf8mb4_0900_ai_ci LIKE ?",
                        "%" + aranan + "%") > 0) {
                    gectigi.add(sutun);
                }
            }
        }
        return gectigi;
    }

    private TestUser kaydol() {
        String govde = "{\"username\": \"" + kullaniciAdi + "\", \"email\": \"" + eposta + "\", \"displayName\": \""
                + gorunenAd + "\", \"password\": \"" + PAROLA + "\"}";
        assertThat(mvc.post().uri("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(govde))
                .hasStatus(HttpStatus.CREATED);
        MvcTestResult giris = mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"" + kullaniciAdi + "\", \"password\": \"" + PAROLA + "\"}").exchange();
        String bearer = "Bearer " + read(giris, "$.accessToken");
        MvcTestResult ben = mvc.get().uri("/api/me").header(HttpHeaders.AUTHORIZATION, bearer).exchange();
        return new TestUser(((Number) read(ben, "$.id")).longValue(), kullaniciAdi, bearer);
    }

    private void sil() {
        assertThat(hesabiSil(giden)).hasStatus(HttpStatus.NO_CONTENT);
    }

    private MvcTestResult hesabiSil(TestUser kisi) {
        return send(DELETE, kisi, "/api/me", govde());
    }

    private MvcTestResult yoneticiSiler(TestUser yonetici, TestUser kisi) {
        return send(DELETE, yonetici, "/api/users/" + kisi.id(), null);
    }

    private static String govde() {
        return "{\"password\": \"" + PAROLA + "\"}";
    }

    private void yaz(TestUser yazan, Long oda, String icerik) {
        assertThat(send(POST, yazan, "/api/rooms/" + oda + "/messages", "{\"content\": \"" + icerik + "\"}"))
                .hasStatus(HttpStatus.CREATED);
    }

    private Long oturum(Long oda) {
        MvcTestResult yeni = send(POST, kalan, "/api/study-sessions",
                "{\"title\": \"Ders\", \"roomId\": " + oda + ", \"rounds\": 4}");
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        return ((Number) read(yeni, "$.id")).longValue();
    }

    private void durum(Long oturum, String durum) {
        assertThat(send(PATCH, kalan, "/api/study-sessions/" + oturum, "{\"status\": \"" + durum + "\"}"))
                .hasStatus(HttpStatus.OK);
    }

    private void katil(TestUser kisi, Long oturum) {
        assertThat(send(POST, kisi, "/api/study-sessions/" + oturum + "/participants", null))
                .hasStatus(HttpStatus.CREATED);
    }

    private Long mulakatOdasi(TestUser sahip, TestUser uye) {
        Long oda = rooms.create(sahip, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 2);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        return oda;
    }

    private Long mulakat(Long oda, TestUser acan, TestUser mulakatci, TestUser aday) {
        MvcTestResult yeni = send(POST, acan, MULAKATLAR, "{\"roomId\": " + oda + ", \"interviewerId\": "
                + mulakatci.id() + ", \"candidateId\": " + aday.id() + ", \"topic\": \"Java\", "
                + "\"category\": \"TECHNICAL\", \"scheduledAt\": \"2027-01-05T10:00:00Z\"}");
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        return ((Number) read(yeni, "$.id")).longValue();
    }

    private void tamamla(Long id, TestUser mulakatci, TestUser aday) {
        for (var adim : List.of(Map.entry(mulakatci, "ROUND_1"), Map.entry(mulakatci, "ROUND_2"),
                Map.entry(aday, "COMPLETED"))) {
            assertThat(send(PATCH, adim.getKey(), MULAKATLAR + "/" + id, "{\"status\": \"" + adim.getValue() + "\"}"))
                    .hasStatus(HttpStatus.OK);
        }
    }

    private void geriBildirim(Long id, TestUser yazan, String yorum) {
        assertThat(send(POST, yazan, MULAKATLAR + "/" + id + "/feedback",
                "{\"technical\": 4, \"communication\": 4, \"problemSolving\": 4, \"comment\": \"" + yorum + "\"}"))
                .hasStatus(HttpStatus.CREATED);
    }

    private int say(String sorgu, Object... degerler) {
        return veritabani.queryForObject(sorgu, Integer.class, degerler);
    }

    /** İki isteği aynı anda gönderir ve durum kodlarını sırayla döner. */
    private static List<Integer> birlikte(Supplier<MvcTestResult> biri, Supplier<MvcTestResult> digeri)
            throws Exception {
        CyclicBarrier kapi = new CyclicBarrier(2);
        List<CompletableFuture<Integer>> istekler = List.of(biri, digeri).stream()
                .map(istek -> CompletableFuture.supplyAsync(() -> {
                    try {
                        kapi.await(10, TimeUnit.SECONDS);
                    } catch (Exception hata) {
                        throw new IllegalStateException(hata);
                    }
                    return istek.get().getResponse().getStatus();
                }))
                .toList();
        return List.of(istekler.get(0).get(30, TimeUnit.SECONDS), istekler.get(1).get(30, TimeUnit.SECONDS));
    }
}
