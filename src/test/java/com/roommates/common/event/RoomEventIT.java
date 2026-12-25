package com.roommates.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.util.concurrent.CyclicBarrier;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.common.event.MemberRemoved.Reason;
import com.roommates.common.event.SessionChanged.Kind;
import com.roommates.message.dto.MessageResponse;
import com.roommates.room.RoomRepository;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

/** Değiştiren her uç, commit'ten sonra doğru türde ve gövdede tek olay bırakır; değişmeyen hiçbir şey bırakmaz. */
@Import(RoomEventIT.Dinleyici.class)
@MockitoSpyBean(types = RoomRepository.class)
class RoomEventIT extends AbstractIT {
    private static final String VIDEO = "dQw4w9WgXcQ";

    private Kayit kayit;
    private RoomRepository odaDeposu;
    private TransactionTemplate islem;
    private TestUser sahip;
    private TestUser uye;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        kayit = baglam.getBean(Kayit.class);
        odaDeposu = baglam.getBean(RoomRepository.class);
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        sahip = users.create();
        uye = users.create();
    }

    @Test
    void messages() {
        Long oda = oda(RoomType.WATCH);
        String yol = "/api/rooms/" + oda + "/messages";

        Long mesaj = id(tekOlay(oda, RoomEventType.MESSAGE_CREATED,
                () -> send(POST, uye, yol, "{\"content\": \"Merhaba\"}"),
                olay -> assertThat(((MessageResponse) olay.payload()).content()).isEqualTo("Merhaba")));

        tekOlay(oda, RoomEventType.MESSAGE_UPDATED,
                () -> send(PATCH, uye, yol + "/" + mesaj, "{\"content\": \"Selam\"}"),
                olay -> {
                    MessageResponse govde = (MessageResponse) olay.payload();
                    assertThat(govde.id()).isEqualTo(mesaj);
                    assertThat(govde.content()).isEqualTo("Selam");
                    assertThat(govde.editedAt()).isNotNull();
                });

        tekOlay(oda, RoomEventType.MESSAGE_DELETED, () -> send(DELETE, uye, yol + "/" + mesaj, null),
                olay -> assertThat(olay.payload()).isEqualTo(mesaj));
    }

    @Test
    void members() {
        Long oda = oda(RoomType.WATCH);
        TestUser yeni = users.create();
        String uyeler = "/api/rooms/" + oda + "/members";

        tekOlay(oda, RoomEventType.MEMBERS_CHANGED, () -> send(POST, yeni, uyeler, null),
                olay -> assertThat(olay.payload()).isEqualTo(new MembersChanged(yeni.id())));
        olaysiz(oda, () -> send(POST, yeni, uyeler, null));

        tekOlay(oda, RoomEventType.MEMBERS_CHANGED,
                () -> send(PATCH, sahip, uyeler + "/" + yeni.id(), "{\"role\": \"MODERATOR\"}"),
                olay -> assertThat(olay.payload()).isEqualTo(new MembersChanged(yeni.id())));
        olaysiz(oda, () -> send(PATCH, sahip, uyeler + "/" + yeni.id(), "{\"role\": \"MODERATOR\"}"));

        tekOlay(oda, RoomEventType.MEMBER_REMOVED, () -> send(DELETE, yeni, uyeler + "/" + yeni.id(), null),
                olay -> assertThat(olay.payload()).isEqualTo(new MemberRemoved(yeni.id(), Reason.LEFT)));
        tekOlay(oda, RoomEventType.MEMBER_REMOVED, () -> send(DELETE, sahip, uyeler + "/" + uye.id(), null),
                olay -> assertThat(olay.payload()).isEqualTo(new MemberRemoved(uye.id(), Reason.REMOVED)));
    }

    /** Hesap silinince üyelikler veritabanında basamaklı silinir; odalar bunu yine de öğrenir. */
    @Test
    void deletedAccount_leavesEveryRoom() {
        Long birinci = oda(RoomType.WATCH);
        Long ikinci = oda(RoomType.STUDY);
        TestUser yonetici = users.admin();
        int once = kayit.olaylar.size();

        assertThat(send(DELETE, yonetici, "/api/users/" + uye.id(), null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(kayit.olaylar.subList(once, kayit.olaylar.size()))
                .extracting(RoomEvent::type, RoomEvent::roomId, RoomEvent::payload)
                .containsExactly(
                        Tuple.tuple(RoomEventType.MEMBER_REMOVED, birinci,
                                new MemberRemoved(uye.id(), Reason.ACCOUNT_DELETED)),
                        Tuple.tuple(RoomEventType.MEMBER_REMOVED, ikinci,
                                new MemberRemoved(uye.id(), Reason.ACCOUNT_DELETED)));
    }

    /** Hesap silinirken ayrılma ve rol değişikliği: hangisi önce gelirse gelsin 500 olmaz, üyelik bir kez biter. */
    @ParameterizedTest
    @ValueSource(strings = {"LEAVE", "ROLE"})
    void membershipChange_waitingBehindAccountDeletion(String islemTuru) throws Exception {
        Long oda = oda(RoomType.WATCH);
        TestUser yonetici = users.admin();
        int once = kayit.olaylar.size();

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> uyelikDegistir(islemTuru, oda),
                () -> assertThat(send(DELETE, yonetici, "/api/users/" + uye.id(), null))
                        .hasStatus(HttpStatus.NO_CONTENT));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS))
                .hasStatus(islemTuru.equals("LEAVE") ? HttpStatus.FORBIDDEN : HttpStatus.NOT_FOUND);
        assertThat(kayit.olaylar.subList(once, kayit.olaylar.size()))
                .extracting(RoomEvent::payload)
                .containsExactly(new MemberRemoved(uye.id(), Reason.ACCOUNT_DELETED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"LEAVE", "ROLE"})
    void accountDeletion_waitingBehindMembershipChange(String islemTuru) throws Exception {
        Long oda = oda(RoomType.WATCH);
        TestUser yonetici = users.admin();
        int once = kayit.olaylar.size();

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(DELETE, yonetici, "/api/users/" + uye.id(), null),
                () -> assertThat(uyelikDegistir(islemTuru, oda).getResponse().getStatus()).isBetween(200, 204));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.NO_CONTENT);
        Object[] beklenen = islemTuru.equals("LEAVE")
                ? new Object[] {new MemberRemoved(uye.id(), Reason.LEFT)}
                : new Object[] {new MembersChanged(uye.id()), new MemberRemoved(uye.id(), Reason.ACCOUNT_DELETED)};
        assertThat(kayit.olaylar.subList(once, kayit.olaylar.size()))
                .extracting(RoomEvent::payload)
                .containsExactly(beklenen);
    }

    /** Kilitlenecek odalar okunduktan sonra katılınan oda kilitsiz silinmez; yinelenen istek onu da kilitler. */
    @Test
    void roomJoinedWhileAccountDeletionWaited_makesItRetry() throws Exception {
        Long ilk = oda(RoomType.WATCH);
        Long sonradan = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        TestUser yonetici = users.admin();
        String hesap = "/api/users/" + uye.id();
        int once = kayit.olaylar.size();

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, ilk,
                () -> send(DELETE, yonetici, hesap, null),
                () -> rooms.addMember(sonradan, uye, RoomRole.MEMBER));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.CONFLICT);
        assertThat(kayit.olaylar).hasSize(once);
        assertThat(send(DELETE, yonetici, hesap, null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(kayit.olaylar.subList(once, kayit.olaylar.size()))
                .extracting(RoomEvent::roomId)
                .containsExactly(ilk, sonradan);
    }

    private MvcTestResult uyelikDegistir(String islemTuru, Long oda) {
        String yol = "/api/rooms/" + oda + "/members/" + uye.id();
        if (islemTuru.equals("LEAVE")) {
            return send(DELETE, uye, yol, null);
        }
        return send(PATCH, sahip, yol, "{\"role\": \"MODERATOR\"}");
    }

    @Test
    void videoQueue() {
        Long oda = oda(RoomType.WATCH);
        String yol = "/api/rooms/" + oda + "/videos";
        Long ilk = id(send(POST, uye, yol, video("Birinci", null)));

        MvcTestResult eklenen = tekOlay(oda, RoomEventType.QUEUE_CHANGED,
                () -> send(POST, uye, yol, video("İkinci", null)),
                olay -> assertThat(olay.payload()).isInstanceOf(QueueChanged.class));
        Long ikinci = id(eklenen);

        QueueChanged beklenen = new QueueChanged(ikinci);
        tekOlay(oda, RoomEventType.QUEUE_CHANGED, () -> send(PUT, uye, yol + "/" + ikinci, video("Yeni", 2)),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
        olaysiz(oda, () -> send(PUT, uye, yol + "/" + ikinci, video("Yeni", 2)));
        tekOlay(oda, RoomEventType.QUEUE_CHANGED,
                () -> send(PATCH, sahip, yol + "/" + ikinci, "{\"position\": 1}"),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
        olaysiz(oda, () -> send(PATCH, sahip, yol + "/" + ikinci, "{\"position\": 1, \"title\": \"Yeni\"}"));
        tekOlay(oda, RoomEventType.QUEUE_CHANGED, () -> send(DELETE, sahip, yol + "/" + ilk, null),
                olay -> assertThat(olay.payload()).isEqualTo(new QueueChanged(ilk)));
    }

    @Test
    void studySessions() {
        Long oda = oda(RoomType.STUDY);
        String govde = "{\"title\": \"Ders\", \"roomId\": " + oda
                + ", \"focusMinutes\": 25, \"breakMinutes\": 5, \"rounds\": 4";

        Long oturum = id(tekOlay(oda, RoomEventType.SESSION_CHANGED,
                () -> send(POST, sahip, "/api/study-sessions", govde + "}"),
                olay -> assertThat(olay.payload()).isInstanceOf(SessionChanged.class)));
        String yol = "/api/study-sessions/" + oturum;
        SessionChanged beklenen = new SessionChanged(oturum, Kind.STUDY);

        olaysiz(oda, () -> send(PUT, sahip, yol, govde + ", \"status\": \"PLANNED\"}"));
        tekOlay(oda, RoomEventType.SESSION_CHANGED,
                () -> send(PUT, sahip, yol, govde + ", \"status\": \"RUNNING\"}"),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
        olaysiz(oda, () -> send(PATCH, sahip, yol, "{\"title\": \"Ders\"}"));
        tekOlay(oda, RoomEventType.SESSION_CHANGED, () -> send(PATCH, sahip, yol, "{\"title\": \"Yeni\"}"),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
        tekOlay(oda, RoomEventType.SESSION_CHANGED, () -> send(DELETE, sahip, yol, null),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
    }

    @Test
    void interviewSessions() {
        Long oda = oda(RoomType.INTERVIEW);
        String govde = "{\"roomId\": " + oda + ", \"interviewerId\": " + sahip.id() + ", \"candidateId\": " + uye.id()
                + ", \"topic\": \"Java\", \"category\": \"TECHNICAL\", \"scheduledAt\": \"2027-01-05T10:00:00Z\"";
        String tam = govde + ", \"questionRound1\": \"Soru?\", \"status\": \"SCHEDULED\"}";

        Long oturum = id(tekOlay(oda, RoomEventType.SESSION_CHANGED,
                () -> send(POST, sahip, "/api/interview-sessions", govde + "}"),
                olay -> assertThat(olay.payload()).isInstanceOf(SessionChanged.class)));
        String yol = "/api/interview-sessions/" + oturum;
        SessionChanged beklenen = new SessionChanged(oturum, Kind.INTERVIEW);

        tekOlay(oda, RoomEventType.SESSION_CHANGED, () -> send(PUT, sahip, yol, tam),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
        olaysiz(oda, () -> send(PUT, sahip, yol, tam));
        olaysiz(oda, () -> send(PATCH, sahip, yol, "{\"topic\": \"Java\"}"));
        tekOlay(oda, RoomEventType.SESSION_CHANGED, () -> send(PATCH, sahip, yol, "{\"status\": \"ROUND_1\"}"),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
        // Eşzamanlı iki isteğin yalnız biri adımı atar: tek olay ve iki cevapta aynı soru.
        tekOlay(oda, RoomEventType.SESSION_CHANGED, () -> {
            CyclicBarrier kapi = new CyclicBarrier(2);
            Supplier<MvcTestResult> istek = () -> {
                try {
                    kapi.await(10, TimeUnit.SECONDS);
                } catch (Exception hata) {
                    throw new IllegalStateException(hata);
                }
                return send(PATCH, sahip, yol, "{\"status\": \"ROUND_2\"}");
            };
            var ikinci = CompletableFuture.supplyAsync(istek);
            MvcTestResult biri = istek.get();
            MvcTestResult digeri = ikinci.join();
            assertThat(digeri).hasStatus(HttpStatus.OK);
            assertThat((String) read(digeri, "$.questionRound2")).isEqualTo(read(biri, "$.questionRound2"));
            return biri;
        }, olay -> assertThat(olay.payload()).isEqualTo(beklenen));
        tekOlay(oda, RoomEventType.SESSION_CHANGED, () -> send(DELETE, sahip, yol, null),
                olay -> assertThat(olay.payload()).isEqualTo(beklenen));
    }

    @Test
    void roomDeletion() {
        Long oda = oda(RoomType.WATCH);

        tekOlay(oda, RoomEventType.ROOM_DELETED, () -> send(DELETE, sahip, "/api/rooms/" + oda, null),
                olay -> assertThat(olay.payload()).isNull());
    }

    /** Olay değişiklikle aynı transaction'dadır: geri alınan isteğin olayı commit dinleyicisine hiç ulaşmaz. */
    @Test
    void rolledBackChanges_deliverNothing() {
        Long izleme = oda(RoomType.WATCH);
        Long calisma = oda(RoomType.STUDY);
        Long mulakat = oda(RoomType.INTERVIEW);
        TestUser yeni = users.create();
        TestUser yonetici = users.admin();
        // Video eklemiş hesap silinemez; silme için hiçbir şey yazmamış bir üye gerekir.
        TestUser silinecek = users.create();
        rooms.addMember(izleme, silinecek, RoomRole.MEMBER);
        String mesajlar = "/api/rooms/" + izleme + "/messages";
        String videolar = "/api/rooms/" + izleme + "/videos";
        Long mesaj = id(send(POST, uye, mesajlar, "{\"content\": \"Kalacak\"}"));
        Long video = id(send(POST, uye, videolar, video("Kalacak", null)));
        int once = kayit.olaylar.size();

        List<Supplier<MvcTestResult>> istekler = List.of(
                () -> send(POST, uye, mesajlar, "{\"content\": \"Yeni\"}"),
                () -> send(PATCH, uye, mesajlar + "/" + mesaj, "{\"content\": \"Yeni\"}"),
                () -> send(DELETE, uye, mesajlar + "/" + mesaj, null),
                () -> send(POST, uye, videolar, video("Yeni", null)),
                () -> send(PATCH, uye, videolar + "/" + video, "{\"title\": \"Yeni\"}"),
                () -> send(DELETE, uye, videolar + "/" + video, null),
                () -> send(POST, yeni, "/api/rooms/" + izleme + "/members", null),
                () -> send(PATCH, sahip, "/api/rooms/" + izleme + "/members/" + uye.id(), "{\"role\": \"MODERATOR\"}"),
                () -> send(DELETE, sahip, "/api/rooms/" + izleme + "/members/" + uye.id(), null),
                () -> send(POST, sahip, "/api/study-sessions",
                        "{\"title\": \"Ders\", \"roomId\": " + calisma + ", \"rounds\": 4}"),
                () -> send(POST, sahip, "/api/interview-sessions", "{\"roomId\": " + mulakat + ", \"interviewerId\": "
                        + sahip.id() + ", \"candidateId\": " + uye.id() + ", \"topic\": \"Java\", "
                        + "\"category\": \"TECHNICAL\", \"scheduledAt\": \"2027-01-05T10:00:00Z\"}"),
                () -> send(DELETE, yonetici, "/api/users/" + silinecek.id(), null),
                () -> send(DELETE, sahip, "/api/rooms/" + izleme, null));
        for (Supplier<MvcTestResult> istek : istekler) {
            islem.executeWithoutResult(durum -> {
                assertThat(istek.get().getResponse().getStatus()).isBetween(200, 299);
                durum.setRollbackOnly();
            });
        }

        assertThat(kayit.olaylar).hasSize(once);
    }

    private MvcTestResult tekOlay(Long oda, RoomEventType tur, Supplier<MvcTestResult> istek,
                                  Consumer<RoomEvent> govde) {
        int once = kayit.olaylar.size();
        MvcTestResult sonuc = istek.get();
        assertThat(sonuc.getResponse().getStatus()).isBetween(200, 299);

        List<RoomEvent> yeni = kayit.olaylar.subList(once, kayit.olaylar.size());
        assertThat(yeni).extracting(RoomEvent::type).containsExactly(tur);
        assertThat(yeni.get(0).roomId()).isEqualTo(oda);
        assertThat(yeni.get(0).at()).isNotNull();
        govde.accept(yeni.get(0));
        return sonuc;
    }

    private void olaysiz(Long oda, Supplier<MvcTestResult> istek) {
        int once = kayit.olaylar.size();
        assertThat(istek.get().getResponse().getStatus()).isBetween(200, 299);
        assertThat(kayit.olaylar.subList(once, kayit.olaylar.size())).as("oda " + oda).isEmpty();
    }

    /** Sahibi {@code sahip}, bir üyesi {@code uye} olan açık oda. */
    private Long oda(RoomType tur) {
        Long oda = rooms.create(sahip, tur, RoomVisibility.PUBLIC, tur == RoomType.INTERVIEW ? 2 : 5);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        return oda;
    }

    private static String video(String baslik, Integer sira) {
        return "{\"youtubeVideoId\": \"" + VIDEO + "\", \"title\": \"" + baslik + "\""
                + (sira == null ? "" : ", \"position\": " + sira) + "}";
    }

    private static Long id(MvcTestResult sonuc) {
        Integer id = read(sonuc, "$.id");
        return id.longValue();
    }

    static class Kayit {
        private final List<RoomEvent> olaylar = new CopyOnWriteArrayList<>();

        @TransactionalEventListener
        void kaydet(RoomEvent olay) {
            olaylar.add(olay);
        }
    }

    @TestConfiguration
    static class Dinleyici {
        @Bean
        Kayit roomEventKaydi() {
            return new Kayit();
        }
    }
}
