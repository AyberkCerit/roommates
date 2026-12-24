package com.roommates.room;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.room.dto.InviteCreateRequest;
import com.roommates.room.dto.InviteResponse;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Kod yazan işlemler önce odayı kilitler; rol ve görünürlük kilitten sonra okunur. */
@Service
public class InviteServiceImpl implements InviteService {
    // DATETIME sütununun alabileceğinden sonrası.
    private static final Instant SON_TARIH_SINIRI = Instant.parse("+10000-01-01T00:00:00Z");

    private final RoomRepository odaDeposu;
    private final RoomInviteRepository davetDeposu;
    private final UserRepository kullaniciDeposu;
    private final RoomAccess odaErisimi;
    private final Clock saat;

    public InviteServiceImpl(RoomRepository odaDeposu,
                             RoomInviteRepository davetDeposu,
                             UserRepository kullaniciDeposu,
                             RoomAccess odaErisimi,
                             Clock saat) {
        this.odaDeposu = odaDeposu;
        this.davetDeposu = davetDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.odaErisimi = odaErisimi;
        this.saat = saat;
    }

    @Override
    @Transactional
    public InviteResponse create(Long roomId, Long userId, InviteCreateRequest istek) {
        Room oda = odayiKilitle(roomId);
        odaErisimi.requireModerator(roomId, userId);
        if (oda.getVisibility() == RoomVisibility.PUBLIC) {
            throw new InvalidRequestException("Davet kodu yalnız özel odalar için üretilebilir");
        }

        Instant simdi = Instant.now(saat);
        Instant sonKullanma = null;
        if (istek != null) {
            sonKullanma = sonKullanmayiDenetle(istek.expiresAt(), simdi);
        }
        User olusturan = kullaniciDeposu.findById(userId)
                .orElseThrow(() -> new InvalidRequestException("Giriş yapan kullanıcı bulunamadı"));

        RoomInvite davet = davetDeposu.save(
                new RoomInvite(oda, olusturan, InviteCode.generate(), sonKullanma, simdi));
        return InviteResponse.from(davet);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InviteResponse> findAll(Long roomId, Long userId, PageQuery sayfa) {
        odaErisimi.requireModerator(roomId, userId);

        List<InviteResponse> davetler = davetDeposu.findPageByRoomId(roomId, sayfa).stream()
                .map(InviteResponse::from)
                .toList();
        return PageResponse.of(davetler, sayfa, davetDeposu.countByRoomId(roomId));
    }

    @Override
    @Transactional
    public void revoke(Long roomId, Long inviteId, Long userId) {
        odayiKilitle(roomId);
        odaErisimi.requireModerator(roomId, userId);

        RoomInvite davet = davetDeposu.findByRoomIdAndId(roomId, inviteId)
                .orElseThrow(() -> new ResourceNotFoundException("Davet", inviteId));
        davet.revoke();
    }

    // Saklanacak hassasiyete indirilir, sonra karşılaştırılır: kaydedilen an da gelecekte kalır.
    private Instant sonKullanmayiDenetle(Instant istenen, Instant simdi) {
        if (istenen == null) {
            return null;
        }
        Instant sonKullanma = istenen.truncatedTo(ChronoUnit.MICROS);
        if (!sonKullanma.isAfter(simdi)) {
            throw new InvalidRequestException("expiresAt gelecekte olmalı");
        }
        if (!sonKullanma.isBefore(SON_TARIH_SINIRI)) {
            throw new InvalidRequestException("expiresAt 10000 yılından önce olmalı");
        }
        return sonKullanma;
    }

    // Transaction'ın ilk sorgusu olmalı (bkz. findByIdForUpdate).
    private Room odayiKilitle(Long roomId) {
        return odaDeposu.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Oda", roomId));
    }
}
