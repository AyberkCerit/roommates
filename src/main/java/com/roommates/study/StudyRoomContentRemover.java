package com.roommates.study;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;
import com.roommates.room.RoomRepository;

/**
 * Silinen odanın çalışma oturumları. Başlamış oturumlardaki katılımlar, odak süresi ve oda adıyla geçmişte kalır
 * (ODA-11); hiç başlamamış oturumunkiler oturumla birlikte silinir.
 */
@Component
public class StudyRoomContentRemover implements RoomContentRemover {
    private final StudySessionRepository oturumDeposu;
    private final StudyParticipantRepository katilimDeposu;
    private final RoomRepository odaDeposu;
    private final Clock saat;

    public StudyRoomContentRemover(StudySessionRepository oturumDeposu,
                                   StudyParticipantRepository katilimDeposu,
                                   RoomRepository odaDeposu,
                                   Clock saat) {
        this.oturumDeposu = oturumDeposu;
        this.katilimDeposu = katilimDeposu;
        this.odaDeposu = odaDeposu;
        this.saat = saat;
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        String odaAdi = odaDeposu.findById(roomId).orElseThrow().getName();
        Instant simdi = Instant.now(saat);
        katilimDeposu.findByRoomId(roomId).stream()
                .filter(katilim -> katilim.getSession().getStartedAt() != null)
                .collect(Collectors.groupingBy(
                        katilim -> List.of(katilim.getSession().getId(), katilim.getUser().getId()),
                        LinkedHashMap::new, Collectors.toList()))
                .values()
                .forEach(satirlar -> gecmiseCevir(satirlar, odaAdi, simdi));
        // Toplu silme bekleyen değişikliği kendiliğinden yazmaz; yazılmazsa ayrılan satırlar da basamaklı silinir.
        katilimDeposu.flush();
        oturumDeposu.deleteByRoomId(roomId);
    }

    /** İlk satır geçmişe kalır; diğerleri oturuma bağlı olduğu için onunla birlikte silinir. */
    private void gecmiseCevir(List<StudyParticipant> satirlar, String odaAdi, Instant simdi) {
        StudySession oturum = satirlar.get(0).getSession();
        satirlar.stream().filter(katilim -> katilim.getLeftAt() == null).forEach(katilim -> katilim.leave(simdi));
        satirlar.get(0).keepAsHistory(odaAdi, oturum.getTitle(), StudyAttendance.of(oturum, satirlar, simdi));
    }
}
