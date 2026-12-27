package com.roommates.coach;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.coach.CoachPrompt.Statement;
import com.roommates.coach.dto.CoachRequest;
import com.roommates.coach.dto.CoachSuggestionResponse;
import com.roommates.coach.dto.CoachSuggestionResponse.Source;
import com.roommates.common.error.CoachUnavailableException;
import com.roommates.common.error.DailyLimitExceededException;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.interview.InterviewCategory;
import com.roommates.interview.InterviewSession;
import com.roommates.interview.InterviewSessionRepository;
import com.roommates.interview.InterviewStatus;
import com.roommates.room.RoomAccess;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/**
 * Bir istek dört kısa transaction'dır: yetki, günlük sınır, model cevap verince yetkinin yinelenmesi ve
 * sonucun yazılması. Model ilk ikisinden sonra, hiçbir transaction açık değilken çalışır; yoksa cevabını bekleyen
 * her istek bir veritabanı bağlantısı tutardı.
 */
@Service
public class CoachServiceImpl implements CoachService {
    private static final Logger logYazici = LoggerFactory.getLogger(CoachServiceImpl.class);
    private static final int EN_COK_DENEME = 2;
    private static final String UYARI = "Bu öneriyi yapay zekâ üretti ve hatalı olabilir; sormadan önce kaynak "
            + "notlardan doğrulayın.";
    /**
     * Süren bir istek süre sınırını en çok bu kadar aşar: sonucu yazmak için bağlantı havuzunda 30 sn beklediği
     * olur, gerisi arama ve model dışındaki işlerin payıdır.
     */
    private static final Duration BEKLEYEN_PAYI = Duration.ofSeconds(60);

    private final InterviewSessionRepository mulakatDeposu;
    private final UserRepository kullaniciDeposu;
    private final AiCallRepository cagriDeposu;
    private final RoomAccess odaErisimi;
    private final KnowledgeIndex indeks;
    private final CoachModel model;
    private final Clock saat;
    private final TransactionTemplate okumaIslemi;
    private final TransactionTemplate yazmaIslemi;
    private final int gunlukSinir;
    private final Duration sureSiniri;

    public CoachServiceImpl(InterviewSessionRepository mulakatDeposu,
                            UserRepository kullaniciDeposu,
                            AiCallRepository cagriDeposu,
                            RoomAccess odaErisimi,
                            KnowledgeIndex indeks,
                            CoachModel model,
                            Clock saat,
                            PlatformTransactionManager islemYoneticisi,
                            @Value("${roommates.coach.daily-limit}") int gunlukSinir,
                            @Value("${roommates.coach.time-limit}") Duration sureSiniri) {
        this.mulakatDeposu = mulakatDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.cagriDeposu = cagriDeposu;
        this.odaErisimi = odaErisimi;
        this.indeks = indeks;
        this.model = model;
        this.saat = saat;
        this.okumaIslemi = new TransactionTemplate(islemYoneticisi);
        this.okumaIslemi.setReadOnly(true);
        this.yazmaIslemi = new TransactionTemplate(islemYoneticisi);
        this.gunlukSinir = gunlukSinir;
        this.sureSiniri = sureSiniri;
    }

    @Override
    public CoachSuggestionResponse suggest(Long interviewId, CoachRequest request, Long userId) {
        Konu konu = okumaIslemi.execute(durum -> mulakatciIcinOku(interviewId, userId));
        Long cagriId = yazmaIslemi.execute(durum -> hakKullan(userId));

        CagriOzeti ozet = new CagriOzeti();
        try {
            CoachSuggestionResponse oneri = oner(konu, request, ozet);
            // Model çalışırken tur, mülakatçı veya üyelik değişmiş olabilir; artık yetkisi olmayana beklenen cevap
            // verilmez (D14). Model çağrısı yine başarılıdır ve haktan düşer (YZ-07); yoksa her çağrıda rol
            // değiştiren iki kişi modeli sınırsız kullanırdı.
            okumaIslemi.executeWithoutResult(durum -> mulakatciIcinOku(interviewId, userId));
            return oneri;
        } finally {
            // Beklenmeyen hatada da yazılır; PENDING kalan satır bir süre haktan düşerdi.
            sonucuYaz(cagriId, ozet);
        }
    }

    /** Yazılamaması hazır cevabı düşürmez, asıl hatayı da örtmez; satır PENDING kalır ve süresi dolunca sayılmaz. */
    private void sonucuYaz(Long cagriId, CagriOzeti ozet) {
        try {
            yazmaIslemi.executeWithoutResult(durum -> cagriDeposu.finish(cagriId, ozet.sonuc, ozet.sureMs,
                    ozet.istemTokeni, ozet.cevapTokeni));
        } catch (RuntimeException hata) {
            logYazici.warn("Koç çağrısının sonucu yazılamadı: {}",
                    NestedExceptionUtils.getMostSpecificCause(hata).getClass().getSimpleName());
        }
    }

    private Konu mulakatciIcinOku(Long mulakatId, Long userId) {
        InterviewSession mulakat = mulakatDeposu.findById(mulakatId)
                .orElseThrow(() -> new ResourceNotFoundException("Mülakat oturumu", mulakatId));
        odaErisimi.requireMember(mulakat.getRoom().getId(), userId);
        if (mulakat.getStatus() == InterviewStatus.COMPLETED) {
            throw new ForbiddenOperationException("Tamamlanmış mülakat için öneri istenemez");
        }
        User turunMulakatcisi = mulakat.currentInterviewer();
        if (turunMulakatcisi == null || !userId.equals(turunMulakatcisi.getId())) {
            throw new ForbiddenOperationException("Koçtan yalnız o turun mülakatçısı öneri isteyebilir");
        }
        return new Konu(UserText.clean(mulakat.getTopic()), mulakat.getCategory());
    }

    /** Kilit ilk sorgudur: eşzamanlı istekler burada sıraya girer ve her biri öncekinin satırını sayar. */
    private Long hakKullan(Long userId) {
        User kullanici = kullaniciDeposu.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı", userId));
        Instant simdi = Instant.now(saat);
        Instant gunBasi = simdi.truncatedTo(ChronoUnit.DAYS);
        Instant bekleyenSiniri = simdi.minus(sureSiniri).minus(BEKLEYEN_PAYI);
        if (cagriDeposu.countUsed(userId, gunBasi, gunBasi.plus(1, ChronoUnit.DAYS), bekleyenSiniri) >= gunlukSinir) {
            throw new DailyLimitExceededException(gunlukSinir);
        }
        return cagriDeposu.save(new AiCall(kullanici, simdi)).getId();
    }

    private CoachSuggestionResponse oner(Konu konu, CoachRequest istek, CagriOzeti ozet) {
        TimeBudget sure = new TimeBudget(sureSiniri);
        String odak = UserText.clean(istek.focus());
        String sorgu = (konu.metin() + " " + odak).strip();

        // Yalnız görünmez karakterlerden oluşan konu boştur; boş sorgu yine de bölüm bulurdu.
        List<KnowledgeSection> bolumler = konu.metin().isEmpty()
                ? List.of()
                : sure.run(() -> indeks.search(sorgu, konu.kategori()));
        if (bolumler.isEmpty()) {
            ozet.sonuc = AiCallOutcome.NO_SOURCE;
            // Arama konu ile odağı birlikte kullanır; reddin nedeni yalnız odak da olabilir.
            String neyin = odak.isEmpty() || konu.metin().isEmpty()
                    ? "Bu konu"
                    : "Bu konu, verdiğiniz odakla birlikte";
            throw new InvalidRequestException(neyin + " bilgi notlarında yok; koç yalnız notlardaki konularda öneri "
                    + "verir");
        }

        CoachPrompt istem = new CoachPrompt(konu.metin(), konu.kategori(), istek.level(), odak, bolumler);
        for (int deneme = 1; deneme <= EN_COK_DENEME && !sure.isSpent(); deneme++) {
            CoachModelResult cevap = modeleSor(istem, sure, ozet);
            if (cevap.isUsable(istem.statements().size())) {
                ozet.sonuc = AiCallOutcome.OK;
                return cevabaCevir(cevap, istem.statements());
            }
        }
        throw new CoachUnavailableException();
    }

    /** Tek deneme. Süresini ve token'larını toplama ekler ve içeriksiz tek satırla günlüğe yazar (YZ-09). */
    private CoachModelResult modeleSor(CoachPrompt istem, TimeBudget sure, CagriOzeti ozet) {
        long baslangic = System.nanoTime();
        CoachModelResult cevap = null;
        try {
            cevap = sure.run(() -> model.generate(istem));
            return cevap;
        } finally {
            long sureMs = Duration.ofNanos(System.nanoTime() - baslangic).toMillis();
            Integer istemTokeni = cevap == null ? null : cevap.promptTokens();
            Integer cevapTokeni = cevap == null ? null : cevap.completionTokens();
            ozet.ekle(sureMs, istemTokeni, cevapTokeni);
            boolean kullanilir = cevap != null && cevap.isUsable(istem.statements().size());
            logYazici.info("Dil modeli çağrısı: sonuç={}, süre={} ms, istem={} token, cevap={} token",
                    kullanilir ? AiCallOutcome.OK : AiCallOutcome.FAILED, sureMs, istemTokeni, cevapTokeni);
        }
    }

    /**
     * Maddeleri ve kaynakları model yazmaz: seçtiği numaralardaki not ifadeleri aynen gösterilir, kaynaklar da onların
     * bölümleridir (D13).
     */
    private static CoachSuggestionResponse cevabaCevir(CoachModelResult cevap, List<Statement> ifadeler) {
        List<Statement> secilenler = cevap.pointNumbers().stream().map(no -> ifadeler.get(no - 1)).toList();
        List<Source> kaynaklar = secilenler.stream().map(Statement::section)
                .map(bolum -> new Source(bolum.docId(), bolum.docTitle(), bolum.section()))
                .distinct()
                .toList();
        return new CoachSuggestionResponse(cevap.question(), secilenler.stream().map(Statement::text).toList(),
                cevap.followUp(), kaynaklar, UYARI);
    }

    /** Mülakattan modele gereken kadarı; varlık transaction dışına çıkmaz. */
    private record Konu(String metin, InterviewCategory kategori) {
    }

    /** Satıra yazılacak sonuç; süre ve token'lar bütün denemelerin toplamıdır. */
    private static final class CagriOzeti {
        private AiCallOutcome sonuc = AiCallOutcome.FAILED;
        private long sureMs;
        private Integer istemTokeni;
        private Integer cevapTokeni;

        private void ekle(long denemeMs, Integer istem, Integer cevap) {
            sureMs += denemeMs;
            istemTokeni = topla(istemTokeni, istem);
            cevapTokeni = topla(cevapTokeni, cevap);
        }

        // Bilinmeyen sayı 0 sayılmaz: hiçbiri bilinmiyorsa toplam da bilinmez.
        private static Integer topla(Integer toplam, Integer yeni) {
            if (toplam == null || yeni == null) {
                return toplam == null ? yeni : toplam;
            }
            return toplam + yeni;
        }
    }
}
