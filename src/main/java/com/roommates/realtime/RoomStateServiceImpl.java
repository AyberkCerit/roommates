package com.roommates.realtime;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.playback.PlaybackRepository;
import com.roommates.playback.dto.PlaybackResponse;
import com.roommates.realtime.dto.RoomStateResponse;
import com.roommates.room.OnlineMembers;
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
    private final OnlineMembers cevrimiciler;

    public RoomStateServiceImpl(RoomAccess odaErisimi, StudySessionRepository oturumDeposu,
                                PlaybackRepository oynatmaDeposu, Clock saat, OnlineMembers cevrimiciler) {
        this.cevrimiciler = cevrimiciler;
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
            oynatma = PlaybackResponse.of(oynatmaDeposu.findByRoomId(roomId), simdi);
        }
        return new RoomStateResponse(oynatma, oturumDeposu.findRunningByRoomId(roomId)
                .map(oturum -> StudyClock.phaseAt(oturum.getStartedAt(), oturum.getFocusMinutes(),
                        oturum.getBreakMinutes(), oturum.getRounds(), simdi))
                .orElse(null), List.copyOf(cevrimiciler.onlineUserIds(roomId)));
    }
}
