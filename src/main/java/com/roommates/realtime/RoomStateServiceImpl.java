package com.roommates.realtime;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.playback.PlaybackRepository;
import com.roommates.playback.dto.PlaybackResponse;
import com.roommates.realtime.dto.RoomStateResponse;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomType;
import com.roommates.study.StudyClock;
import com.roommates.study.StudySessionRepository;

@Service
public class RoomStateServiceImpl implements RoomStateService {
    private final RoomAccess odaErisimi;
    private final StudySessionRepository oturumDeposu;
    private final PlaybackRepository oynatmaDeposu;
    private final Clock saat;

    public RoomStateServiceImpl(RoomAccess odaErisimi, StudySessionRepository oturumDeposu,
                                PlaybackRepository oynatmaDeposu, Clock saat) {
        this.oynatmaDeposu = oynatmaDeposu;
        this.odaErisimi = odaErisimi;
        this.oturumDeposu = oturumDeposu;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public RoomStateResponse state(Long roomId, Long userId) {
        RoomType tur = odaErisimi.requireMember(roomId, userId).getRoom().getType();
        Instant simdi = Instant.now(saat);
        PlaybackResponse oynatma = null;
        if (tur == RoomType.WATCH) {
            oynatma = oynatmaDeposu.findByRoomId(roomId)
                    .map(durum -> PlaybackResponse.from(durum, simdi))
                    .orElseGet(() -> PlaybackResponse.empty(simdi));
        }
        return new RoomStateResponse(oynatma, oturumDeposu.findRunningByRoomId(roomId)
                .map(oturum -> StudyClock.phaseAt(oturum.getStartedAt(), oturum.getFocusMinutes(),
                        oturum.getBreakMinutes(), oturum.getRounds(), simdi))
                .orElse(null), null);
    }
}
