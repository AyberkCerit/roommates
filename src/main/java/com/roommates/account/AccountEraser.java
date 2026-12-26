package com.roommates.account;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ConflictException;
import com.roommates.common.event.AccountAccessEnded;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.MemberRemoved;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.interview.InterviewSessionRepository;
import com.roommates.message.MessageRepository;
import com.roommates.room.RoomDeletionService;
import com.roommates.room.RoomInviteRepository;
import com.roommates.room.RoomMembershipRepository;
import com.roommates.room.RoomRepository;
import com.roommates.study.StudyParticipantRepository;
import com.roommates.user.LastAdminGuard;
import com.roommates.user.Role;
import com.roommates.user.User;
import com.roommates.user.UserEraser;
import com.roommates.user.UserRepository;
import com.roommates.video.VideoQueueItemRepository;

/**
 * HSP-10, tek transaction'da. Sahip olunan odalar burada silinir, davet kodları iptal edilir; kalan satırlara
 * veritabanı davranır: üyelik, engel, çalışma katılımı ve yapay zekâ çağrısı basamaklı silinir; mesajın,
 * videonun, mülakatın ve geri bildirimin kişiyi gösteren sütunu boşalır.
 */
@Component
public class AccountEraser implements UserEraser {
    private final UserRepository kullaniciDeposu;
    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final RoomInviteRepository davetDeposu;
    private final StudyParticipantRepository katilimDeposu;
    private final InterviewSessionRepository mulakatDeposu;
    private final MessageRepository mesajDeposu;
    private final VideoQueueItemRepository videoDeposu;
    private final RoomDeletionService odaSilici;
    private final LastAdminGuard yoneticiKorumasi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;

    public AccountEraser(UserRepository kullaniciDeposu,
                         RoomRepository odaDeposu,
                         RoomMembershipRepository uyelikDeposu,
                         RoomInviteRepository davetDeposu,
                         StudyParticipantRepository katilimDeposu,
                         InterviewSessionRepository mulakatDeposu,
                         MessageRepository mesajDeposu,
                         VideoQueueItemRepository videoDeposu,
                         RoomDeletionService odaSilici,
                         LastAdminGuard yoneticiKorumasi,
                         ApplicationEventPublisher olayYayinci,
                         Clock saat) {
        this.kullaniciDeposu = kullaniciDeposu;
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.davetDeposu = davetDeposu;
        this.katilimDeposu = katilimDeposu;
        this.mulakatDeposu = mulakatDeposu;
        this.mesajDeposu = mesajDeposu;
        this.videoDeposu = videoDeposu;
        this.odaSilici = odaSilici;
        this.yoneticiKorumasi = yoneticiKorumasi;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void erase(Long userId) {
        // Kilit sırası: önce ilgili odalar artan numarayla, sonra kullanıcı. Liste hangi odaların kilitleneceğini
        // bilmek için kilitsiz okunur; READ_COMMITTED bu okumanın sonrakileri dondurmasını önler. Arada silinen
        // oda atlanır.
        SortedSet<Long> kilitlenenler = ilgiliOdalar(userId);
        kilitlenenler.forEach(odaDeposu::findByIdForUpdate);
        boolean yoneticiKilitlendi = yoneticiKorumasi.requireAnotherAdmin(userId);
        User kullanici = kullaniciDeposu.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı", userId));
        // Denetimden sonra yönetici yapılmışsa diğer yöneticiler artık sıraya uygun kilitlenemez.
        if (!yoneticiKilitlendi && kullanici.getRoles().stream().anyMatch(rol -> Role.ADMIN.equals(rol.getName()))) {
            throw new ConflictException("Kullanıcının rolleri bu sırada değişti, yeniden deneyin");
        }

        // Kilitlerden sonraki liste kesindir: yeni oda veya katılım kullanıcı kilidini bekler. Arada eklenen odanın
        // kilidi artık sıraya uygun alınamaz; kilitsiz silmek yerine istek yinelenir.
        if (!kilitlenenler.containsAll(ilgiliOdalar(userId))) {
            throw new ConflictException("Kullanıcının odaları bu sırada değişti, yeniden deneyin");
        }

        odaDeposu.findIdsByOwnerId(userId).forEach(odaSilici::delete);
        davetDeposu.revokeByCreatorId(userId);
        // Silinen odalardaki üyelikler yukarıda gitti; onlar için yalnız ROOM_DELETED yayınlanır. Olay silmeden önce
        // yayınlanır ki açık çalışma katılımı da kapansın.
        List<Long> kalanOdalar = uyelikDeposu.findRoomIdsByUserId(userId);
        for (Long roomId : kalanOdalar) {
            olayYayinci.publishEvent(new RoomEvent(RoomEventType.MEMBER_REMOVED, roomId, Instant.now(saat),
                    new MemberRemoved(userId, MemberRemoved.Reason.ACCOUNT_DELETED)));
        }
        // Odasız oturumda kalan son kişi buysa oturuma artık kimse ulaşamaz (SRS §5.3). Kişinin sütunu veritabanında
        // boşaldıktan sonra silinir; sahip olunan odalar yukarıda silindiği için onların oturumları da listededir.
        List<Long> odasizMulakatlar = mulakatDeposu.findIdsWithoutRoomByParticipant(userId);
        olayYayinci.publishEvent(new AccountAccessEnded(userId));
        kullaniciDeposu.delete(kullanici);
        kullaniciDeposu.flush();
        if (!odasizMulakatlar.isEmpty()) {
            mulakatDeposu.deleteWithoutPeople(odasizMulakatlar);
        }
    }

    /**
     * Silmenin satırına dokunduğu odalar: sahip olunan, üye olunan ve kişinin çalışma katılımı, mülakatı, mesajı,
     * videosu veya davet kodu bulunanlar. Ayrılmış veya engellenmiş kişinin üyeliği gitmiş ama bu satırları odada
     * kalmıştır; oda kilitlenmezse o odadaki bir silme veya yazmayla deadlock olur.
     */
    private SortedSet<Long> ilgiliOdalar(Long userId) {
        SortedSet<Long> odalar = new TreeSet<>(odaDeposu.findIdsByOwnerId(userId));
        odalar.addAll(uyelikDeposu.findRoomIdsByUserId(userId));
        odalar.addAll(katilimDeposu.findRoomIdsByUserId(userId));
        odalar.addAll(mulakatDeposu.findRoomIdsByParticipant(userId));
        odalar.addAll(mesajDeposu.findRoomIdsByAuthorId(userId));
        odalar.addAll(videoDeposu.findRoomIdsByAddedById(userId));
        odalar.addAll(davetDeposu.findRoomIdsByCreatorId(userId));
        return odalar;
    }
}
