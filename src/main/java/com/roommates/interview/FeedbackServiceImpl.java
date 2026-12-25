package com.roommates.interview;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ConflictException;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.interview.dto.FeedbackRequest;
import com.roommates.interview.dto.FeedbackResponse;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.user.User;

/** Yazan işlemler önce odayı kilitler. Geri bildirim odaya yayınlanmaz; onu yalnız iki kişi görür. */
@Service
public class FeedbackServiceImpl implements FeedbackService {
    private static final Duration DUZENLEME_SURESI = Duration.ofHours(24);

    private final FeedbackRepository geriBildirimDeposu;
    private final InterviewSessionRepository mulakatDeposu;
    private final RoomAccess odaErisimi;
    private final Clock saat;

    public FeedbackServiceImpl(FeedbackRepository geriBildirimDeposu,
                               InterviewSessionRepository mulakatDeposu,
                               RoomAccess odaErisimi,
                               Clock saat) {
        this.geriBildirimDeposu = geriBildirimDeposu;
        this.mulakatDeposu = mulakatDeposu;
        this.odaErisimi = odaErisimi;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public List<FeedbackResponse> findAll(Long sessionId, Long userId) {
        katilimciIcinOturum(sessionId, userId);
        return geriBildirimDeposu.findBySessionIdAndUserId(sessionId, userId).stream()
                .map(FeedbackResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public FeedbackResponse findById(Long sessionId, Long feedbackId, Long userId) {
        katilimciIcinOturum(sessionId, userId);
        InterviewFeedback geriBildirim = geriBildirimiBul(sessionId, feedbackId);
        if (!ayniKisi(geriBildirim.getAuthor(), userId) && !ayniKisi(geriBildirim.getReceiver(), userId)) {
            throw new ForbiddenOperationException("Geri bildirimi yalnız veren ve alan görebilir");
        }
        return FeedbackResponse.from(geriBildirim);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FeedbackResponse create(Long sessionId, FeedbackRequest istek, Long userId) {
        Room oda = odayiKilitle(sessionId);
        InterviewSession mulakat = katilimciIcinOturum(sessionId, userId);
        if (mulakat.getStatus() != InterviewStatus.COMPLETED) {
            throw new InvalidRequestException("Geri bildirim yalnız tamamlanmış mülakata bırakılabilir");
        }
        if (geriBildirimDeposu.existsBySessionIdAndAuthorId(sessionId, userId)) {
            throw new ConflictException("Bu oturum için zaten geri bildirim bıraktınız");
        }

        User yazar = mulakat.getInterviewer();
        User alici = mulakat.getCandidate();
        if (ayniKisi(alici, userId)) {
            yazar = mulakat.getCandidate();
            alici = mulakat.getInterviewer();
        }
        Instant simdi = simdi();
        InterviewFeedback yeni = geriBildirimDeposu.save(new InterviewFeedback(mulakat, yazar, alici,
                istek.technical(), istek.communication(), istek.problemSolving(), istek.comment(), simdi));
        oda.touch(simdi);
        return FeedbackResponse.from(yeni);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FeedbackResponse update(Long sessionId, Long feedbackId, FeedbackRequest istek, Long userId) {
        odayiKilitle(sessionId);
        katilimciIcinOturum(sessionId, userId);
        InterviewFeedback geriBildirim = geriBildirimiBul(sessionId, feedbackId);
        if (!ayniKisi(geriBildirim.getAuthor(), userId)) {
            throw new ForbiddenOperationException("Geri bildirimi yalnız yazan düzenleyebilir");
        }
        Instant simdi = simdi();
        if (simdi.isAfter(geriBildirim.getCreatedAt().plus(DUZENLEME_SURESI))) {
            throw new InvalidRequestException(
                    "Geri bildirim yalnız gönderildikten sonraki 24 saat içinde düzenlenebilir");
        }
        geriBildirim.edit(istek.technical(), istek.communication(), istek.problemSolving(), istek.comment(), simdi);
        return FeedbackResponse.from(geriBildirim);
    }

    // Oturumun odası yalnız kendisinden öğrenilir; RoomAccess#lockRoom'daki istisnanın koşulları burada da geçerlidir.
    private Room odayiKilitle(Long sessionId) {
        Long roomId = mulakatDeposu.findRoomId(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Mülakat oturumu", sessionId));
        return odaErisimi.lockRoom(roomId);
    }

    /** Oturum yoksa 404; odanın üyesi olan iki katılımcısından biri değilse 403. */
    private InterviewSession katilimciIcinOturum(Long sessionId, Long userId) {
        InterviewSession mulakat = mulakatDeposu.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Mülakat oturumu", sessionId));
        odaErisimi.requireMember(mulakat.getRoom().getId(), userId);
        if (!mulakat.isParticipant(userId)) {
            throw new ForbiddenOperationException("Bu işlemi yalnız oturumun mülakatçısı veya adayı yapabilir");
        }
        return mulakat;
    }

    private InterviewFeedback geriBildirimiBul(Long sessionId, Long feedbackId) {
        return geriBildirimDeposu.findById(feedbackId)
                .filter(geriBildirim -> geriBildirim.getSession().getId().equals(sessionId))
                .orElseThrow(() -> new ResourceNotFoundException("Geri bildirim", feedbackId));
    }

    private static boolean ayniKisi(User kisi, Long userId) {
        return kisi != null && kisi.getId().equals(userId);
    }

    // Saklanan hassasiyet; cevapta görünen an sonraki okumada değişmez.
    private Instant simdi() {
        return Instant.now(saat).truncatedTo(ChronoUnit.MICROS);
    }
}
