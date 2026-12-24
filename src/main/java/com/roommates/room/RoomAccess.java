package com.roommates.room;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.ResourceNotFoundException;

/**
 * Oda içi yetkinin tek yeri (SRS §3.10, final oda yetki matrisi). Oda yoksa 404, yetki yoksa 403 üretir.
 * Platform yöneticisinin ayrıcalığı yoktur. Odayı kilitleyen servis bunu kilitten sonra çağırır.
 */
@Component
public class RoomAccess {
    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;

    public RoomAccess(RoomRepository odaDeposu, RoomMembershipRepository uyelikDeposu) {
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
    }

    /**
     * Odayı transaction sonuna kadar yazma kilidiyle okur; oda yoksa 404. Odaya bağlı satır ekleyen,
     * {@link Room#touch} çağıran veya sayıp sonra yazan işlem bunu transaction'ın ilk veritabanı erişimi
     * olarak çağırır: MySQL anlık görüntüyü ilk okumada alır, önce okuyup sonra kilitleyen kod eski veriyi
     * görür. Yetki denetlemez; yetki bundan sonra sorulur.
     */
    public Room lockRoom(Long roomId) {
        return odaDeposu.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Oda", roomId));
    }

    /** Açık odayı herkes, özel odayı yalnız üyeleri görür. */
    public Room requireVisible(Long roomId, Long userId) {
        Room oda = odayiBul(roomId);
        if (oda.getVisibility() == RoomVisibility.PRIVATE
                && uyelikDeposu.findByRoomIdAndUserId(roomId, userId).isEmpty()) {
            throw new ForbiddenOperationException("Özel odayı yalnız üyeleri görebilir");
        }
        return oda;
    }

    public RoomMembership requireMember(Long roomId, Long userId) {
        odayiBul(roomId);
        return uyelikDeposu.findByRoomIdAndUserId(roomId, userId)
                .orElseThrow(() -> new ForbiddenOperationException("Bu işlemi yalnız oda üyeleri yapabilir"));
    }

    /** Sahip de moderatörün yapabildiği her şeyi yapar. */
    public RoomMembership requireModerator(Long roomId, Long userId) {
        RoomMembership uyelik = requireMember(roomId, userId);
        if (uyelik.getRole() != RoomRole.MODERATOR && uyelik.getRole() != RoomRole.OWNER) {
            throw new ForbiddenOperationException("Bu işlemi yalnız oda sahibi veya moderatör yapabilir");
        }
        return uyelik;
    }

    public RoomMembership requireOwner(Long roomId, Long userId) {
        RoomMembership uyelik = requireMember(roomId, userId);
        if (uyelik.getRole() != RoomRole.OWNER) {
            throw new ForbiddenOperationException("Bu işlemi yalnız oda sahibi yapabilir");
        }
        return uyelik;
    }

    private Room odayiBul(Long roomId) {
        Optional<Room> bulunan = odaDeposu.findById(roomId);
        if (bulunan.isEmpty()) {
            throw new ResourceNotFoundException("Oda", roomId);
        }
        return bulunan.get();
    }
}
