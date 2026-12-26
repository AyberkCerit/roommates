package com.roommates.playback;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.roommates.video.VideoQueueItem;

/**
 * Odanın oynatma durumu; oda başına bir satır. Konum, {@code measuredAt} anındaki konumdur; sonrası saatten
 * hesaplanır. Yalnız oda kilidi altında değişir.
 */
@Entity
@Table(name = "playback_states")
public class PlaybackState {
    @Id
    @Column(name = "room_id")
    private Long roomId;

    /** Yüklü video; yoksa {@code null}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "video_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private VideoQueueItem video;

    @Column(name = "playing", nullable = false)
    private boolean playing;

    @Column(name = "position_seconds", nullable = false)
    private double positionSeconds;

    @Column(name = "measured_at", nullable = false)
    private Instant measuredAt;

    protected PlaybackState() {
    }

    PlaybackState(Long roomId) {
        this.roomId = roomId;
    }

    /** {@code now} anındaki konum. Saat geri alınsa da saklanan konumun altına inmez. */
    public double positionAt(Instant now) {
        if (!playing) {
            return positionSeconds;
        }
        long gecenNano = Math.max(Duration.between(measuredAt, now).toNanos(), 0);
        return positionSeconds + gecenNano / 1_000_000_000.0;
    }

    /**
     * Yeni durum. Ölçüm anı her değişiklikte ilerler (saat aynı kalsa ya da geri alınsa da): istemci eski bir
     * olayı bununla ayırır.
     */
    void change(VideoQueueItem video, boolean playing, double positionSeconds, Instant now) {
        Instant an = now.truncatedTo(ChronoUnit.MICROS);
        if (measuredAt != null && !an.isAfter(measuredAt)) {
            an = measuredAt.plus(1, ChronoUnit.MICROS);
        }
        this.video = video;
        this.playing = playing;
        this.positionSeconds = positionSeconds;
        this.measuredAt = an;
    }

    public VideoQueueItem getVideo() {
        return video;
    }

    public boolean isPlaying() {
        return playing;
    }

    public double getPositionSeconds() {
        return positionSeconds;
    }

    public Instant getMeasuredAt() {
        return measuredAt;
    }
}
