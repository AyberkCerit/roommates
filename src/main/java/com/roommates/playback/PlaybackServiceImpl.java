package com.roommates.playback;

import java.time.Clock;
import java.time.Instant;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ConflictException;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.common.event.VideoWithdrawn;
import com.roommates.playback.dto.PlaybackCommand;
import com.roommates.playback.dto.PlaybackCommand.Action;
import com.roommates.playback.dto.PlaybackResponse;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomType;
import com.roommates.user.User;
import com.roommates.user.UserRepository;
import com.roommates.video.VideoQueueItem;
import com.roommates.video.VideoQueueItemRepository;

/** Ortak oynatma durumu sunucudadır (ZMN-02). Komut önce odayı kilitler: eşzamanlı iki komut sıraya girer. */
@Service
public class PlaybackServiceImpl implements PlaybackService {
    /** Videonun uzunluğunu sunucu bilmez; konumun üst sınırı bir gündür. */
    private static final double EN_BUYUK_KONUM = 86_400;

    private final PlaybackRepository durumDeposu;
    private final VideoQueueItemRepository videoDeposu;
    private final RoomAccess odaErisimi;
    private final UserRepository kullaniciDeposu;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;

    public PlaybackServiceImpl(PlaybackRepository durumDeposu,
                               VideoQueueItemRepository videoDeposu,
                               RoomAccess odaErisimi,
                               UserRepository kullaniciDeposu,
                               ApplicationEventPublisher olayYayinci,
                               Clock saat) {
        this.durumDeposu = durumDeposu;
        this.videoDeposu = videoDeposu;
        this.odaErisimi = odaErisimi;
        this.kullaniciDeposu = kullaniciDeposu;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public PlaybackResponse state(Long roomId, Long userId) {
        izlemeOdasiOlmali(odaErisimi.requireMember(roomId, userId).getRoom());
        Instant simdi = Instant.now(saat);
        return PlaybackResponse.of(durumDeposu.findByRoomId(roomId), simdi);
    }

    @Override
    @Transactional
    public void execute(Long roomId, PlaybackCommand komut, Long userId) {
        Room oda = odaErisimi.lockRoom(roomId);
        // Bağlantı CONNECT'te doğrulandı; hesap, komut kilidi beklerken kapatılmış olabilir.
        if (!kullaniciDeposu.findById(userId).map(User::isEnabled).orElse(false)) {
            throw new ForbiddenOperationException("Hesap devre dışı");
        }
        odaErisimi.requireModerator(roomId, userId);
        izlemeOdasiOlmali(oda);
        if (komut.action() == null) {
            throw new InvalidRequestException("action boş olamaz");
        }
        Instant simdi = Instant.now(saat);
        if (komut.action() == Action.LOAD) {
            yukle(roomId, komut, simdi);
        } else {
            oynatmayiDegistir(oda, komut, simdi);
        }
    }

    /** Silinen ya da başka bir videoya dönüşen video çalmayı sürdürmez. */
    @EventListener
    public void videoWithdrawn(VideoWithdrawn olay) {
        durumDeposu.findByRoomId(olay.roomId())
                .filter(durum -> durum.getVideo() != null && durum.getVideo().getId().equals(olay.videoId()))
                .ifPresent(durum -> {
                    Instant simdi = Instant.now(saat);
                    durum.change(null, false, 0, simdi);
                    degisti(olay.roomId(), durum, simdi);
                });
    }

    private void yukle(Long roomId, PlaybackCommand komut, Instant simdi) {
        if (komut.videoId() == null) {
            throw new InvalidRequestException("videoId boş olamaz");
        }
        double konum = komut.positionSeconds() == null ? 0 : gecerliKonum(komut.positionSeconds());
        VideoQueueItem video = videoDeposu.findById(komut.videoId())
                .filter(bulunan -> bulunan.getRoom().getId().equals(roomId))
                .orElseThrow(() -> new ResourceNotFoundException("Video", komut.videoId()));

        PlaybackState durum = durumDeposu.findByRoomId(roomId).orElse(null);
        if (durum == null) {
            durum = new PlaybackState(roomId);
            durum.change(video, false, konum, simdi);
            durumDeposu.save(durum);
        } else if (durum.getVideo() != null && durum.getVideo().getId().equals(video.getId())
                && !durum.isPlaying() && durum.getPositionSeconds() == konum) {
            return;
        } else {
            durum.change(video, false, konum, simdi);
        }
        degisti(roomId, durum, simdi);
    }

    private void oynatmayiDegistir(Room oda, PlaybackCommand komut, Instant simdi) {
        PlaybackState durum = durumDeposu.findByRoomId(oda.getId())
                .filter(bulunan -> bulunan.getVideo() != null)
                .orElseThrow(() -> new ConflictException("Yüklü video yok"));
        if (komut.videoId() != null && !komut.videoId().equals(durum.getVideo().getId())) {
            throw new ConflictException("Komut artık yüklü olmayan bir video için");
        }

        boolean oynuyor = durum.isPlaying();
        // Gece boyu çalar bırakılan video sınırı aşabilir; karşılaştırma bu değerle yapılır, saklanan konum aşmaz.
        double konum = durum.positionAt(simdi);
        switch (komut.action()) {
            case PLAY -> {
                if (oynuyor && komut.positionSeconds() == null) {
                    return;
                }
                oynuyor = true;
                if (komut.positionSeconds() != null) {
                    konum = gecerliKonum(komut.positionSeconds());
                }
            }
            case PAUSE -> {
                if (!oynuyor) {
                    return;
                }
                oynuyor = false;
            }
            case SEEK -> {
                if (komut.positionSeconds() == null) {
                    throw new InvalidRequestException("positionSeconds boş olamaz");
                }
                double hedef = gecerliKonum(komut.positionSeconds());
                if (hedef == konum) {
                    return;
                }
                konum = hedef;
            }
            case LOAD -> throw new IllegalStateException("LOAD ayrı işlenir");
        }
        durum.change(durum.getVideo(), oynuyor, Math.min(konum, EN_BUYUK_KONUM), simdi);
        oda.touch(simdi);
        degisti(oda.getId(), durum, simdi);
    }

    private static double gecerliKonum(double konum) {
        // NaN hiçbir karşılaştırmayı geçmez.
        if (!(konum >= 0 && konum <= EN_BUYUK_KONUM)) {
            throw new InvalidRequestException("positionSeconds 0 ile 86400 arasında olmalı");
        }
        return konum;
    }

    private static void izlemeOdasiOlmali(Room oda) {
        if (oda.getType() != RoomType.WATCH) {
            throw new InvalidRequestException("Ortak oynatma yalnız izleme odasında yapılabilir");
        }
    }

    private void degisti(Long roomId, PlaybackState durum, Instant simdi) {
        olayYayinci.publishEvent(new RoomEvent(RoomEventType.PLAYBACK_CHANGED, roomId, simdi,
                PlaybackResponse.from(durum, simdi)));
    }
}
