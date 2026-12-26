package com.roommates.video;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.QueueChanged;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.common.event.VideoWithdrawn;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomMembership;
import com.roommates.room.RoomType;
import com.roommates.video.dto.VideoCreateRequest;
import com.roommates.video.dto.VideoPatchRequest;
import com.roommates.video.dto.VideoResponse;
import com.roommates.video.dto.VideoUpdateRequest;

/** Kuyruğu değiştiren her işlem önce odayı kilitler; yetki, video sayısı ve sıralar kilitten sonra okunur. */
@Service
public class VideoQueueServiceImpl implements VideoQueueService {
    private static final int EN_FAZLA_VIDEO = 200;

    private final VideoQueueItemRepository videoDeposu;
    private final RoomAccess odaErisimi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;

    public VideoQueueServiceImpl(VideoQueueItemRepository videoDeposu,
                                 RoomAccess odaErisimi,
                                 ApplicationEventPublisher olayYayinci,
                                 Clock saat) {
        this.videoDeposu = videoDeposu;
        this.odaErisimi = odaErisimi;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public List<VideoResponse> findAll(Long roomId, Long userId) {
        odaErisimi.requireMember(roomId, userId);

        List<VideoResponse> cevaplar = new ArrayList<>();
        for (VideoQueueItem video : videoDeposu.findByRoomId(roomId)) {
            cevaplar.add(VideoResponse.from(video));
        }
        return cevaplar;
    }

    @Override
    @Transactional(readOnly = true)
    public VideoResponse findById(Long roomId, Long videoId, Long userId) {
        odaErisimi.requireMember(roomId, userId);
        return VideoResponse.from(videoyuBul(roomId, videoId));
    }

    @Override
    @Transactional
    public VideoResponse create(Long roomId, VideoCreateRequest istek, Long userId) {
        Room oda = odaErisimi.lockRoom(roomId);
        RoomMembership uyelik = odaErisimi.requireMember(roomId, userId);

        int videoSayisi = videoDeposu.countByRoomId(roomId);
        int kuyrugunSonu = videoSayisi + 1;
        int sira = kuyrugunSonu;
        if (istek.position() != null) {
            sira = istek.position();
        }
        // Araya eklemek diğer videoların sırasını değiştirir.
        if (sira != kuyrugunSonu) {
            odaErisimi.requireModerator(roomId, userId);
        }

        if (oda.getType() != RoomType.WATCH) {
            throw new InvalidRequestException("Video yalnız izleme odasına eklenebilir");
        }
        if (videoSayisi >= EN_FAZLA_VIDEO) {
            throw new InvalidRequestException("Kuyrukta en çok " + EN_FAZLA_VIDEO + " video olabilir");
        }
        if (sira < 1 || sira > kuyrugunSonu) {
            throw new InvalidRequestException("Geçersiz sıra: 1 ile " + kuyrugunSonu + " arasında olmalı");
        }

        videoDeposu.shiftPositions(roomId, sira, videoSayisi, 1);

        Instant simdi = Instant.now(saat);
        VideoQueueItem yeniVideo = new VideoQueueItem(istek.youtubeVideoId(), istek.title(), sira,
                oda, uyelik.getUser(), simdi);
        videoDeposu.save(yeniVideo);
        oda.touch(simdi);
        kuyrukDegisti(roomId, yeniVideo.getId());

        return VideoResponse.from(yeniVideo);
    }

    @Override
    @Transactional
    public VideoResponse update(Long roomId, Long videoId, VideoUpdateRequest istek, Long userId) {
        Room oda = odaErisimi.lockRoom(roomId);
        VideoQueueItem video = degistirilecekVideoyuBul(roomId, videoId, userId);
        VideoResponse onceki = VideoResponse.from(video);

        if (!istek.position().equals(video.getPosition())) {
            odaErisimi.requireModerator(roomId, userId);
            tasi(oda, video, istek.position());
        }
        video.setYoutubeVideoId(istek.youtubeVideoId());
        video.setTitle(istek.title());

        return kaydet(onceki, video);
    }

    @Override
    @Transactional
    public VideoResponse patch(Long roomId, Long videoId, VideoPatchRequest istek, Long userId) {
        Room oda = odaErisimi.lockRoom(roomId);
        VideoQueueItem video = degistirilecekVideoyuBul(roomId, videoId, userId);
        boolean siraDegisiyor = istek.position() != null && !istek.position().equals(video.getPosition());
        if (siraDegisiyor) {
            odaErisimi.requireModerator(roomId, userId);
        }

        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }

        VideoResponse onceki = VideoResponse.from(video);
        if (siraDegisiyor) {
            tasi(oda, video, istek.position());
        }
        if (istek.youtubeVideoId() != null) {
            video.setYoutubeVideoId(istek.youtubeVideoId());
        }
        if (istek.title() != null) {
            video.setTitle(istek.title());
        }

        return kaydet(onceki, video);
    }

    @Override
    @Transactional
    public void delete(Long roomId, Long videoId, Long userId) {
        odaErisimi.lockRoom(roomId);
        VideoQueueItem video = degistirilecekVideoyuBul(roomId, videoId, userId);

        int eskiSira = video.getPosition();
        int videoSayisi = videoDeposu.countByRoomId(roomId);

        // Silmeden önce: sonrasında veritabanı yüklü videoyu kendisi boşaltır ve dinleyici bunu göremez.
        olayYayinci.publishEvent(new VideoWithdrawn(roomId, videoId));
        videoDeposu.delete(video);
        videoDeposu.shiftPositions(roomId, eskiSira + 1, videoSayisi, -1);
        kuyrukDegisti(roomId, videoId);
    }

    // Aynı değerleri yineleyen güncelleme bir değişiklik değildir; olay yayınlanmaz.
    private VideoResponse kaydet(VideoResponse onceki, VideoQueueItem video) {
        VideoResponse sonraki = VideoResponse.from(videoDeposu.update(video));
        if (!sonraki.equals(onceki)) {
            kuyrukDegisti(sonraki.roomId(), sonraki.id());
        }
        // Ekleyen kendi videosunu değiştirebilir, ama çalanı değiştirememeli.
        if (!sonraki.youtubeVideoId().equals(onceki.youtubeVideoId())) {
            olayYayinci.publishEvent(new VideoWithdrawn(sonraki.roomId(), sonraki.id()));
        }
        return sonraki;
    }

    private void kuyrukDegisti(Long roomId, Long videoId) {
        olayYayinci.publishEvent(new RoomEvent(RoomEventType.QUEUE_CHANGED, roomId, Instant.now(saat),
                new QueueChanged(videoId)));
    }

    private void tasi(Room oda, VideoQueueItem video, int yeniSira) {
        Long roomId = oda.getId();
        int eskiSira = video.getPosition();
        int videoSayisi = videoDeposu.countByRoomId(roomId);

        if (yeniSira < 1 || yeniSira > videoSayisi) {
            throw new InvalidRequestException("Geçersiz sıra: 1 ile " + videoSayisi + " arasında olmalı");
        }

        if (yeniSira < eskiSira) {
            videoDeposu.shiftPositions(roomId, yeniSira, eskiSira - 1, 1);
        }
        if (yeniSira > eskiSira) {
            videoDeposu.shiftPositions(roomId, eskiSira + 1, yeniSira, -1);
        }
        video.setPosition(yeniSira);
        oda.touch(Instant.now(saat));
    }

    /** Videoyu ekleyen üye ile moderatör değiştirir ve siler; sıra için ayrıca moderatör olmak gerekir. */
    private VideoQueueItem degistirilecekVideoyuBul(Long roomId, Long videoId, Long userId) {
        odaErisimi.requireMember(roomId, userId);
        VideoQueueItem video = videoyuBul(roomId, videoId);
        if (video.getAddedBy() == null || !video.getAddedBy().getId().equals(userId)) {
            odaErisimi.requireModerator(roomId, userId);
        }
        return video;
    }

    private VideoQueueItem videoyuBul(Long roomId, Long videoId) {
        Optional<VideoQueueItem> bulunan = videoDeposu.findById(videoId);
        if (bulunan.isEmpty() || !bulunan.get().getRoom().getId().equals(roomId)) {
            throw new ResourceNotFoundException("Video", videoId);
        }
        return bulunan.get();
    }
}
