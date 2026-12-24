package com.roommates.support;

import java.time.Clock;
import java.time.Instant;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.room.Room;
import com.roommates.room.RoomMembership;
import com.roommates.room.RoomMembershipRepository;
import com.roommates.room.RoomRepository;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.TestUsers.TestUser;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Uçları atlayarak oda ve üyelik kurar; kural denetlemez. Açık bir transaction varsa ona katılır. */
public class TestRooms {
    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final UserRepository kullaniciDeposu;
    private final TransactionTemplate islem;
    private final Clock saat;

    public TestRooms(RoomRepository odaDeposu,
                     RoomMembershipRepository uyelikDeposu,
                     UserRepository kullaniciDeposu,
                     PlatformTransactionManager islemYoneticisi,
                     Clock saat) {
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.islem = new TransactionTemplate(islemYoneticisi);
        this.saat = saat;
    }

    public Long create(TestUser sahip, RoomType tur, RoomVisibility gorunurluk, int enFazlaUye) {
        return create("Test Odası", sahip, tur, gorunurluk, enFazlaUye, Instant.now(saat));
    }

    /** Sahibi OWNER üye olan bir oda açar. */
    public Long create(String ad, TestUser sahip, RoomType tur, RoomVisibility gorunurluk, int enFazlaUye,
                       Instant olusturma) {
        return islem.execute(durum -> {
            User kullanici = kullaniciDeposu.findById(sahip.id()).orElseThrow();
            Room oda = odaDeposu.save(new Room(ad, null, tur, gorunurluk, enFazlaUye, kullanici, olusturma));
            uyelikDeposu.save(new RoomMembership(oda, kullanici, RoomRole.OWNER, olusturma));
            return oda.getId();
        });
    }

    public void addMember(Long roomId, TestUser kisi, RoomRole rol) {
        islem.executeWithoutResult(durum -> uyelikDeposu.save(new RoomMembership(
                odaDeposu.findById(roomId).orElseThrow(),
                kullaniciDeposu.findById(kisi.id()).orElseThrow(),
                rol, Instant.now(saat))));
    }

    public void changeRole(Long roomId, TestUser kisi, RoomRole rol) {
        islem.executeWithoutResult(durum -> uyeligiBul(roomId, kisi).setRole(rol));
    }

    public void removeMember(Long roomId, TestUser kisi) {
        islem.executeWithoutResult(durum -> uyelikDeposu.delete(uyeligiBul(roomId, kisi)));
    }

    public Instant lastActivity(Long roomId) {
        return islem.execute(durum -> odaDeposu.findById(roomId).orElseThrow().getLastActivityAt());
    }

    public void setLastActivity(Long roomId, Instant an) {
        islem.executeWithoutResult(durum -> odaDeposu.findByIdForUpdate(roomId).orElseThrow().touch(an));
    }

    private RoomMembership uyeligiBul(Long roomId, TestUser kisi) {
        return uyelikDeposu.findByRoomIdAndUserId(roomId, kisi.id()).orElseThrow();
    }
}
