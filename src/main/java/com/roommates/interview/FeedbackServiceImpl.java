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
import com.roommates.user.User;

/** Yazan işlemler önce odayı kilitler. Geri bildirim odaya yayınlanmaz; onu yalnız iki kişi görür. */
@Service
public class FeedbackServiceImpl implements FeedbackService {
    private static final Duration DUZENLEME_SURESI = Duration.ofHours(24);

    private final FeedbackRepository geriBildirimDeposu;
    private final ParticipantAccess katilimciErisimi;
    private final Clock saat;

    public FeedbackServiceImpl(FeedbackRepository geriBildirimDeposu,
                               ParticipantAccess katilimciErisimi,
                               Clock saat) {
        this.geriBildirimDeposu = geriBildirimDeposu;
        this.katilimciErisimi = katilimciErisimi;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public List<FeedbackResponse> findAll(Long sessionId, Long userId) {
        katilimciErisimi.require(sessionId, userId);
        return geriBildirimDeposu.findBySessionIdAndUserId(sessionId, userId).stream()
                .map(FeedbackResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public FeedbackResponse findById(Long sessionId, Long feedbackId, Long userId) {
        katilimciErisimi.require(sessionId, userId);
        InterviewFeedback geriBildirim = geriBildirimiBul(sessionId, feedbackId);
        if (!ayniKisi(geriBildirim.getAuthor(), userId) && !ayniKisi(geriBildirim.getReceiver(), userId)) {
            throw new ForbiddenOperationException("Geri bildirimi yalnız veren ve alan görebilir");
        }
        return FeedbackResponse.from(geriBildirim);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FeedbackResponse create(Long sessionId, FeedbackRequest istek, Long userId) {
        InterviewSession mulakat = katilimciErisimi.lockAndRequire(sessionId, userId);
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
        mulakat.getRoom().touch(simdi);
        return FeedbackResponse.from(yeni);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FeedbackResponse update(Long sessionId, Long feedbackId, FeedbackRequest istek, Long userId) {
        katilimciErisimi.lockAndRequire(sessionId, userId);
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
