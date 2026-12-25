package com.roommates.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.context.ApplicationEventPublisher;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.event.RoomEvent;
import com.roommates.interview.dto.InterviewSessionPatchRequest;
import com.roommates.interview.dto.InterviewSessionResponse;
import com.roommates.interview.dto.InterviewSessionUpdateRequest;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomMembership;
import com.roommates.room.RoomMembershipRepository;
import com.roommates.room.RoomRole;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/**
 * Tur durum makinesi bir güvenlik sınırıdır (koçu kimin göreceğini belirler): her durum, hedef, kişi ve metot
 * birleşimi sınanır.
 */
class InterviewRoundsTest {
    private static final Instant SIMDI = Instant.parse("2001-01-01T12:00:00Z");
    private static final Long ODA = 1L;
    private static final Long OTURUM = 4L;
    private static final long MULAKATCI = 2L;
    private static final long ADAY = 3L;
    private static final long UCUNCU = 5L;
    private static final String SORU = "Saklanan soru";

    private final InterviewSessionRepository mulakatDeposu = mock(InterviewSessionRepository.class);
    private final RoomMembershipRepository uyelikDeposu = mock(RoomMembershipRepository.class);
    private final ApplicationEventPublisher olayYayinci = mock(ApplicationEventPublisher.class);
    private final Room oda = mock(Room.class);
    private InterviewSessionService servis;
    private User mulakatci;
    private User aday;

    @BeforeEach
    void hazirla() {
        RoomAccess odaErisimi = mock(RoomAccess.class);
        when(odaErisimi.lockRoom(ODA)).thenReturn(oda);
        when(oda.getId()).thenReturn(ODA);
        when(mulakatDeposu.update(any())).thenAnswer(cagri -> cagri.getArgument(0));
        when(mulakatDeposu.findRoomId(OTURUM)).thenReturn(Optional.of(ODA));
        mulakatci = uye(MULAKATCI);
        aday = uye(ADAY);
        uye(UCUNCU);
        servis = new InterviewSessionServiceImpl(mulakatDeposu, uyelikDeposu, mock(UserRepository.class),
                odaErisimi, new ParticipantAccess(mulakatDeposu, odaErisimi), olayYayinci, Clock.fixed(SIMDI, ZoneOffset.UTC),
                (konu, haric) -> "teknik: " + konu, (konu, haric) -> "davranışsal: " + konu);
    }

    @ParameterizedTest
    @CsvSource({"SCHEDULED, ROUND_1", "ROUND_1, ROUND_2", "ROUND_2, COMPLETED"})
    void status_movesOnlyOneStepForward(InterviewStatus su, InterviewStatus sonraki) {
        for (InterviewStatus hedef : InterviewStatus.values()) {
            assertThat(su.canTransitionTo(hedef)).as(su + " -> " + hedef).isEqualTo(hedef == sonraki);
            assertThat(InterviewStatus.COMPLETED.canTransitionTo(hedef)).isFalse();
        }
    }

    @ParameterizedTest
    @CsvSource({"SCHEDULED, 2", "ROUND_1, 2", "ROUND_2, 3", "COMPLETED,"})
    void currentInterviewer_dependsOnTheRound(InterviewStatus durum, Long beklenen) {
        User soran = oturum(durum).currentInterviewer();

        assertThat(soran == null ? null : soran.getId()).isEqualTo(beklenen);
    }

    static Stream<Arguments> gecisTablosu() {
        List<Arguments> tablo = new ArrayList<>();
        for (InterviewStatus su : InterviewStatus.values()) {
            for (InterviewStatus hedef : InterviewStatus.values()) {
                for (long kisi : new long[] {MULAKATCI, ADAY, UCUNCU}) {
                    for (String metot : new String[] {"PUT", "PATCH"}) {
                        tablo.add(Arguments.of(su, hedef, kisi, metot));
                    }
                }
            }
        }
        return tablo.stream();
    }

    @ParameterizedTest(name = "{0} -> {1}, kişi {2}, {3}")
    @MethodSource("gecisTablosu")
    void transitionTable(InterviewStatus su, InterviewStatus hedef, long kisi, String metot) {
        InterviewSession mulakat = oturum(su);
        long turunMulakatcisi = su == InterviewStatus.ROUND_2 ? ADAY : MULAKATCI;
        Class<? extends RuntimeException> beklenen = null;
        if (kisi == UCUNCU) {
            beklenen = ForbiddenOperationException.class;
        } else if (su == InterviewStatus.COMPLETED) {
            beklenen = InvalidRequestException.class;
        } else if (su != hedef && kisi != turunMulakatcisi) {
            beklenen = ForbiddenOperationException.class;
        } else if (su != hedef && hedef.ordinal() != su.ordinal() + 1) {
            beklenen = InvalidRequestException.class;
        }

        if (beklenen != null) {
            assertThatThrownBy(() -> durumuGonder(metot, mulakat, hedef, kisi)).isInstanceOf(beklenen);
            assertThat(mulakat.getStatus()).isEqualTo(su);
            assertThat(mulakat.getQuestionRound2()).isNull();
            verify(oda, never()).touch(any());
            verify(olayYayinci, never()).publishEvent(any(RoomEvent.class));
            return;
        }
        InterviewSessionResponse cevap = durumuGonder(metot, mulakat, hedef, kisi);

        assertThat(cevap.status()).isEqualTo(hedef);
        if (su == hedef) {
            verify(oda, never()).touch(any());
            verify(olayYayinci, never()).publishEvent(any(RoomEvent.class));
        } else {
            verify(oda).touch(SIMDI);
            verify(olayYayinci).publishEvent(any(RoomEvent.class));
        }
        if (su != hedef && hedef == InterviewStatus.ROUND_2) {
            assertThat(cevap.questionRound2()).isEqualTo("teknik: Java");
        } else {
            assertThat(cevap.questionRound2()).isNull();
        }
    }

    @ParameterizedTest
    @EnumSource(InterviewStatus.class)
    void delete_byStatusAndPerson(InterviewStatus durum) {
        InterviewSession mulakat = oturum(durum);

        assertThatThrownBy(() -> servis.delete(OTURUM, UCUNCU)).isInstanceOf(ForbiddenOperationException.class);
        for (long katilimci : new long[] {MULAKATCI, ADAY}) {
            if (durum == InterviewStatus.COMPLETED) {
                assertThatThrownBy(() -> servis.delete(OTURUM, katilimci)).isInstanceOf(InvalidRequestException.class);
                verify(mulakatDeposu, never()).delete(any());
            } else {
                servis.delete(OTURUM, katilimci);
            }
        }
        if (durum != InterviewStatus.COMPLETED) {
            verify(mulakatDeposu, org.mockito.Mockito.times(2)).delete(mulakat);
        }
    }

    static Stream<Arguments> donanAlanlar() {
        return Stream.of(InterviewStatus.ROUND_1, InterviewStatus.ROUND_2).flatMap(durum ->
                Stream.of("topic", "category", "scheduledAt", "questionRound1").flatMap(alan ->
                        Stream.of("PUT", "PATCH").map(metot -> Arguments.of(durum, alan, metot))));
    }

    /** Koçun önerisi ve geri bildirim bu alanlara dayanır; ilk turdan sonra değişmezler. */
    @ParameterizedTest
    @MethodSource("donanAlanlar")
    void fields_areFrozenOnceTheInterviewStarts(InterviewStatus durum, String alan, String metot) {
        InterviewSession mulakat = oturum(durum);
        String konu = alan.equals("topic") ? "Yeni" : null;
        InterviewCategory kategori = alan.equals("category") ? InterviewCategory.BEHAVIORAL : null;
        Instant zaman = alan.equals("scheduledAt") ? SIMDI.plusSeconds(1) : null;
        String soru = alan.equals("questionRound1") ? "Yeni soru" : null;

        for (long katilimci : new long[] {MULAKATCI, ADAY}) {
            assertThatThrownBy(() -> gonder(metot, mulakat, konu, kategori, soru, null, zaman, katilimci))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessage("Konu, kategori, zaman ve soru yalnız mülakat başlamadan değiştirilebilir");
        }
        assertThat(mulakat.getTopic()).isEqualTo("Java");
        assertThat(mulakat.getCategory()).isEqualTo(InterviewCategory.TECHNICAL);
        assertThat(mulakat.getQuestionRound1()).isEqualTo(SORU);
        assertThat(mulakat.getScheduledAt()).isEqualTo(SIMDI);
    }

    @Test
    void categoryChange_beforeStartWithoutAQuestion_getsANewQuestion() {
        InterviewSession mulakat = oturum(InterviewStatus.SCHEDULED);

        gonder("PATCH", mulakat, null, InterviewCategory.TECHNICAL, null, null, null, ADAY);
        assertThat(mulakat.getQuestionRound1()).isEqualTo(SORU);

        gonder("PATCH", mulakat, "Ekip", InterviewCategory.BEHAVIORAL, null, null, null, ADAY);
        assertThat(mulakat.getQuestionRound1()).isEqualTo("davranışsal: Ekip");

        gonder("PATCH", mulakat, null, InterviewCategory.TECHNICAL, "Kendi sorum", null, null, ADAY);
        assertThat(mulakat.getQuestionRound1()).isEqualTo("Kendi sorum");
    }

    /** Kategori aynı istekte değişip ilk tur başlarsa yeni soru yine üretilir. */
    @Test
    void categoryChange_togetherWithTheFirstStep() {
        InterviewSession mulakat = oturum(InterviewStatus.SCHEDULED);

        gonder("PATCH", mulakat, null, InterviewCategory.BEHAVIORAL, null, InterviewStatus.ROUND_1, null, MULAKATCI);

        assertThat(mulakat.getStatus()).isEqualTo(InterviewStatus.ROUND_1);
        assertThat(mulakat.getQuestionRound1()).isEqualTo("davranışsal: Java");
    }

    private InterviewSessionResponse durumuGonder(String metot, InterviewSession mulakat, InterviewStatus hedef,
                                                  long kisi) {
        return gonder(metot, mulakat, null, null, null, hedef, null, kisi);
    }

    /** {@code null} alan PATCH'te gönderilmez, PUT'ta saklanan değer yinelenir. */
    private InterviewSessionResponse gonder(String metot, InterviewSession mulakat, String konu,
                                            InterviewCategory kategori, String soru, InterviewStatus durum,
                                            Instant zaman, long kisi) {
        if (metot.equals("PATCH")) {
            return servis.patch(OTURUM, new InterviewSessionPatchRequest(null, null, null, null, konu, kategori,
                    soru, durum, zaman), kisi);
        }
        return servis.update(OTURUM, new InterviewSessionUpdateRequest(null, MULAKATCI, ADAY,
                konu != null ? konu : mulakat.getTopic(),
                kategori != null ? kategori : mulakat.getCategory(),
                soru != null ? soru : mulakat.getQuestionRound1(),
                durum != null ? durum : mulakat.getStatus(),
                zaman != null ? zaman : mulakat.getScheduledAt()), kisi);
    }

    private InterviewSession oturum(InterviewStatus durum) {
        InterviewSession mulakat = new InterviewSession("Java", InterviewCategory.TECHNICAL, SORU, durum, SIMDI, oda,
                mulakatci, aday);
        when(mulakatDeposu.findById(OTURUM)).thenReturn(Optional.of(mulakat));
        return mulakat;
    }

    private User uye(Long id) {
        User kisi = mock(User.class);
        when(kisi.getId()).thenReturn(id);
        when(uyelikDeposu.findByRoomIdAndUserId(ODA, id))
                .thenReturn(Optional.of(new RoomMembership(oda, kisi, RoomRole.MEMBER, SIMDI)));
        return kisi;
    }
}
