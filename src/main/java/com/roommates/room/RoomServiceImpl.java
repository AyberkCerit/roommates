package com.roommates.room;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.common.web.SortParser;
import com.roommates.room.dto.RoomCreateRequest;
import com.roommates.room.dto.RoomPatchRequest;
import com.roommates.room.dto.RoomResponse;
import com.roommates.room.dto.RoomUpdateRequest;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

@Service
public class RoomServiceImpl implements RoomService {
    private static final Map<String, String> SIRALAMA_ALANLARI = Map.of(
            "name", "r.name",
            "createdAt", "r.createdAt");
    private static final int AD_EN_AZ = 3;
    private static final int MULAKAT_ODASI_UYE_SAYISI = 2;

    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final RoomInviteRepository davetDeposu;
    private final UserRepository kullaniciDeposu;
    private final RoomAccess odaErisimi;
    private final RoomDeletionService odaSilici;
    private final Clock saat;

    public RoomServiceImpl(RoomRepository odaDeposu,
                           RoomMembershipRepository uyelikDeposu,
                           RoomInviteRepository davetDeposu,
                           UserRepository kullaniciDeposu,
                           RoomAccess odaErisimi,
                           RoomDeletionService odaSilici,
                           Clock saat) {
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.davetDeposu = davetDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.odaErisimi = odaErisimi;
        this.odaSilici = odaSilici;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RoomResponse> findAll(RoomSearch filtre, PageQuery sayfa) {
        String siralama = SortParser.toOrderBy(sayfa.sort(), SIRALAMA_ALANLARI, "createdAt,desc");
        List<Room> odalar = odaDeposu.search(filtre, sayfa, siralama);

        return PageResponse.of(cevaplaraCevir(odalar, filtre.viewerId()), sayfa, odaDeposu.count(filtre));
    }

    @Override
    @Transactional(readOnly = true)
    public RoomResponse findById(Long id, Long userId) {
        Room oda = odaErisimi.requireVisible(id, userId);
        return cevaplaraCevir(List.of(oda), userId).get(0);
    }

    @Override
    @Transactional
    public RoomResponse create(RoomCreateRequest istek, Long userId) {
        Optional<User> bulunan = kullaniciDeposu.findById(userId);
        if (bulunan.isEmpty()) {
            throw new InvalidRequestException("Giriş yapan kullanıcı bulunamadı");
        }
        User sahip = bulunan.get();
        mulakatOdasiIkiKisiliktir(istek.type(), istek.maxMembers());

        Instant simdi = Instant.now(saat);
        Room yeniOda = new Room(istek.name(), istek.description(), istek.type(), istek.visibility(),
                istek.maxMembers(), sahip, simdi);
        odaDeposu.save(yeniOda);
        uyelikDeposu.save(new RoomMembership(yeniOda, sahip, RoomRole.OWNER, simdi));

        return RoomResponse.from(yeniOda, 1, RoomRole.OWNER);
    }

    @Override
    @Transactional
    public RoomResponse update(Long id, RoomUpdateRequest istek, Long userId) {
        Room oda = odayiKilitle(id);
        RoomMembership uyelik = odaErisimi.requireOwner(id, userId);

        tipDegistirilemez(oda, istek.type());
        adiDegistir(oda, istek.name());
        oda.setDescription(istek.description());
        gorunurluguDegistir(oda, istek.visibility());
        enFazlaUyeyiDegistir(oda, istek.maxMembers());

        Room guncel = odaDeposu.update(oda);
        return RoomResponse.from(guncel, uyelikDeposu.countByRoomId(id), uyelik.getRole());
    }

    @Override
    @Transactional
    public RoomResponse patch(Long id, RoomPatchRequest istek, Long userId) {
        Room oda = odayiKilitle(id);
        RoomMembership uyelik = odaErisimi.requireOwner(id, userId);

        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }

        tipDegistirilemez(oda, istek.type());
        if (istek.name() != null) {
            adiDegistir(oda, istek.name());
        }
        if (istek.description() != null) {
            oda.setDescription(istek.description());
        }
        if (istek.visibility() != null) {
            gorunurluguDegistir(oda, istek.visibility());
        }
        if (istek.maxMembers() != null) {
            enFazlaUyeyiDegistir(oda, istek.maxMembers());
        }

        Room guncel = odaDeposu.update(oda);
        return RoomResponse.from(guncel, uyelikDeposu.countByRoomId(id), uyelik.getRole());
    }

    @Override
    @Transactional
    public void delete(Long id, Long userId, boolean admin) {
        odayiKilitle(id);
        if (!admin) {
            odaErisimi.requireOwner(id, userId);
        }
        odaSilici.delete(id);
    }

    // Transaction'ın ilk sorgusu olmalı; üyelik ancak kilitten sonra okunur (bkz. findByIdForUpdate).
    private Room odayiKilitle(Long id) {
        Optional<Room> bulunan = odaDeposu.findByIdForUpdate(id);
        if (bulunan.isEmpty()) {
            throw new ResourceNotFoundException("Oda", id);
        }
        return bulunan.get();
    }

    private void tipDegistirilemez(Room oda, RoomType istenen) {
        if (istenen != null && istenen != oda.getType()) {
            throw new InvalidRequestException("Oda tipi değiştirilemez");
        }
    }

    // Kural sonradan geldi: daha kısa adlı eski odalar adları değişmedikçe düzenlenebilir.
    private void adiDegistir(Room oda, String yeniAd) {
        if (yeniAd.equals(oda.getName())) {
            return;
        }
        if (yeniAd.isBlank() || yeniAd.length() < AD_EN_AZ) {
            throw new InvalidRequestException("Oda adı en az " + AD_EN_AZ + " karakter olmalı");
        }
        oda.setName(yeniAd);
    }

    // Açılan odanın açık davet kodları aynı transaction'da iptal edilir; oda yeniden özel olunca canlanmazlar.
    private void gorunurluguDegistir(Room oda, RoomVisibility yeni) {
        if (oda.getVisibility() == RoomVisibility.PRIVATE && yeni == RoomVisibility.PUBLIC) {
            davetDeposu.revokeOpenByRoomId(oda.getId(), Instant.now(saat));
        }
        oda.setVisibility(yeni);
    }

    // Sınırını zaten aşan eski odalar, sınır değişmedikçe düzenlenebilir.
    private void enFazlaUyeyiDegistir(Room oda, Integer yeniSinir) {
        if (yeniSinir.equals(oda.getMaxMembers())) {
            return;
        }
        mulakatOdasiIkiKisiliktir(oda.getType(), yeniSinir);

        long uyeSayisi = uyelikDeposu.countByRoomId(oda.getId());
        if (yeniSinir < uyeSayisi) {
            throw new InvalidRequestException("En fazla üye sayısı mevcut üye sayısının (" + uyeSayisi
                    + ") altına inemez");
        }
        oda.setMaxMembers(yeniSinir);
    }

    private void mulakatOdasiIkiKisiliktir(RoomType tip, Integer enFazlaUye) {
        if (tip == RoomType.INTERVIEW && enFazlaUye != MULAKAT_ODASI_UYE_SAYISI) {
            throw new InvalidRequestException("Mülakat odasının en fazla üye sayısı "
                    + MULAKAT_ODASI_UYE_SAYISI + " olmalı");
        }
    }

    // Sayılar ve roller sayfanın tamamı için birer sorguyla okunur.
    private List<RoomResponse> cevaplaraCevir(List<Room> odalar, Long userId) {
        if (odalar.isEmpty()) {
            return List.of();
        }

        List<Long> idler = new ArrayList<>();
        for (Room oda : odalar) {
            idler.add(oda.getId());
        }
        Map<Long, Long> uyeSayilari = uyelikDeposu.countByRoomIds(idler);
        Map<Long, RoomRole> roller = uyelikDeposu.findRolesByUserId(userId, idler);

        List<RoomResponse> cevaplar = new ArrayList<>();
        for (Room oda : odalar) {
            cevaplar.add(RoomResponse.from(oda, uyeSayilari.getOrDefault(oda.getId(), 0L),
                    roller.get(oda.getId())));
        }
        return cevaplar;
    }
}
