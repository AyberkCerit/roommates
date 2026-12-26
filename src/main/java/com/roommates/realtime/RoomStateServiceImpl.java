package com.roommates.realtime;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.realtime.dto.RoomStateResponse;
import com.roommates.room.RoomAccess;
import com.roommates.study.StudyClock;
import com.roommates.study.StudySessionRepository;

@Service
public class RoomStateServiceImpl implements RoomStateService {
    private final RoomAccess odaErisimi;
    private final StudySessionRepository oturumDeposu;
    private final Clock saat;

    public RoomStateServiceImpl(RoomAccess odaErisimi, StudySessionRepository oturumDeposu, Clock saat) {
        this.odaErisimi = odaErisimi;
        this.oturumDeposu = oturumDeposu;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public RoomStateResponse state(Long roomId, Long userId) {
        odaErisimi.requireMember(roomId, userId);
        return new RoomStateResponse(null, oturumDeposu.findRunningByRoomId(roomId)
                .map(oturum -> StudyClock.phaseAt(oturum.getStartedAt(), oturum.getFocusMinutes(),
                        oturum.getBreakMinutes(), oturum.getRounds(), Instant.now(saat)))
                .orElse(null), null);
    }
}
