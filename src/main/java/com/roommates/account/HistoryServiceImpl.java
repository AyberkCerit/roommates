package com.roommates.account;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.account.dto.HistoryResponse;
import com.roommates.account.dto.HistoryResponse.InterviewHistoryItem;
import com.roommates.account.dto.HistoryResponse.InterviewRole;
import com.roommates.account.dto.HistoryResponse.StudyHistoryItem;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.interview.FeedbackRepository;
import com.roommates.interview.InterviewFeedback;
import com.roommates.interview.InterviewSession;
import com.roommates.interview.InterviewSessionRepository;
import com.roommates.interview.dto.FeedbackResponse;
import com.roommates.study.StudyAttendance;
import com.roommates.study.StudyParticipant;
import com.roommates.study.StudyParticipantRepository;
import com.roommates.study.StudySession;
import com.roommates.study.StudySessionStatus;
import com.roommates.user.User;

/**
 * Sorgu sayısı kayıt sayısıyla artmaz. Toplam odak süresi bütün geçmişten hesaplandığı için katılımların tamamı
 * okunur ve bellekte sayfalanır; bir kullanıcının katılımı bunun için yeterince azdır.
 */
@Service
public class HistoryServiceImpl implements HistoryService {
    private static final String SILINMIS_KISI = "Silinmiş kullanıcı";

    private final InterviewSessionRepository mulakatDeposu;
    private final FeedbackRepository geriBildirimDeposu;
    private final StudyParticipantRepository katilimDeposu;
    private final Clock saat;

    public HistoryServiceImpl(InterviewSessionRepository mulakatDeposu,
                              FeedbackRepository geriBildirimDeposu,
                              StudyParticipantRepository katilimDeposu,
                              Clock saat) {
        this.mulakatDeposu = mulakatDeposu;
        this.geriBildirimDeposu = geriBildirimDeposu;
        this.katilimDeposu = katilimDeposu;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public HistoryResponse find(Long userId, PageQuery sayfa) {
        List<Calisma> calismalar = calismalari(userId);
        long toplamSaniye = calismalar.stream().mapToLong(Calisma::odakSaniyesi).sum();
        List<StudyHistoryItem> calismaSayfasi = calismalar.stream()
                .skip(sayfa.offset())
                .limit(sayfa.size())
                .map(Calisma::cevap)
                .toList();

        return new HistoryResponse(mulakatlari(userId, sayfa),
                PageResponse.of(calismaSayfasi, sayfa, calismalar.size()), toplamSaniye / 60);
    }

    private PageResponse<InterviewHistoryItem> mulakatlari(Long userId, PageQuery sayfa) {
        List<InterviewSession> mulakatlar = mulakatDeposu.findCompletedByParticipant(userId, sayfa);
        Map<Long, List<InterviewFeedback>> geriBildirimler = mulakatlar.isEmpty()
                ? Map.of()
                : geriBildirimDeposu
                        .findBySessionIdsAndUserId(mulakatlar.stream().map(InterviewSession::getId).toList(), userId)
                        .stream()
                        .collect(Collectors.groupingBy(geriBildirim -> geriBildirim.getSession().getId()));

        List<InterviewHistoryItem> satirlar = mulakatlar.stream()
                .map(mulakat -> cevaba(mulakat, geriBildirimler.getOrDefault(mulakat.getId(), List.of()), userId))
                .toList();
        return PageResponse.of(satirlar, sayfa, mulakatDeposu.countCompletedByParticipant(userId));
    }

    private static InterviewHistoryItem cevaba(InterviewSession mulakat, List<InterviewFeedback> geriBildirimler,
                                               Long userId) {
        InterviewRole rol = InterviewRole.CANDIDATE;
        User diger = mulakat.getInterviewer();
        if (ayniKisi(mulakat.getInterviewer(), userId)) {
            rol = InterviewRole.INTERVIEWER;
            diger = mulakat.getCandidate();
        }
        FeedbackResponse verilen = null;
        FeedbackResponse alinan = null;
        for (InterviewFeedback geriBildirim : geriBildirimler) {
            if (ayniKisi(geriBildirim.getAuthor(), userId)) {
                verilen = FeedbackResponse.from(geriBildirim);
            } else {
                alinan = FeedbackResponse.from(geriBildirim);
            }
        }
        return new InterviewHistoryItem(mulakat.getId(), mulakat.getTopic(), mulakat.getCategory(),
                mulakat.getScheduledAt(), mulakat.getRoomName(), rol,
                diger == null ? SILINMIS_KISI : diger.getDisplayName(),
                mulakat.getQuestionRound1(), mulakat.getQuestionRound2(), verilen, alinan);
    }

    /** Oturum başına tek kayıt, en yeni ilk katılış önce; başlamamış oturum geçmişte yer almaz. */
    private List<Calisma> calismalari(Long userId) {
        Instant simdi = Instant.now(saat);
        List<Calisma> sonuc = new ArrayList<>();
        Map<Long, List<StudyParticipant>> suruyorOlanlar = new LinkedHashMap<>();
        for (StudyParticipant katilim : katilimDeposu.findHistoryByUserId(userId)) {
            StudySession oturum = katilim.getSession();
            if (oturum == null) {
                sonuc.add(new Calisma(katilim.getId(), katilim.getSessionTitle(), katilim.getRoomName(),
                        katilim.getJoinedAt(), katilim.getLeftAt(), katilim.getFocusSeconds()));
            } else if (oturum.getStatus() != StudySessionStatus.PLANNED && oturum.getStartedAt() != null) {
                suruyorOlanlar.computeIfAbsent(oturum.getId(), id -> new ArrayList<>()).add(katilim);
            }
        }
        for (List<StudyParticipant> satirlar : suruyorOlanlar.values()) {
            StudySession oturum = satirlar.get(0).getSession();
            StudyAttendance ozet = StudyAttendance.of(oturum, satirlar, simdi);
            sonuc.add(new Calisma(satirlar.get(0).getId(), oturum.getTitle(), oturum.getRoom().getName(),
                    ozet.firstJoin(), ozet.lastLeave(), ozet.focusSeconds()));
        }
        sonuc.sort(Comparator.comparing(Calisma::katilis).thenComparing(Calisma::kayitId).reversed());
        return sonuc;
    }

    private static boolean ayniKisi(User kisi, Long userId) {
        return kisi != null && kisi.getId().equals(userId);
    }

    private record Calisma(Long kayitId, String baslik, String odaAdi, Instant katilis, Instant ayrilis,
                           long odakSaniyesi) {
        StudyHistoryItem cevap() {
            return new StudyHistoryItem(baslik, odaAdi, katilis, ayrilis, odakSaniyesi / 60);
        }
    }
}
