package com.roommates.room;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ConflictException;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.common.web.SortParser;
import com.roommates.room.dto.BanResponse;
import com.roommates.room.dto.MemberPatchRequest;
import com.roommates.room.dto.MemberResponse;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/**
 * Üyelik ve engel yazan her işlem önce odayı kilitler, rolleri kilitten sonra okur: aynı anda gelen bir
 * yükseltme ile çıkarma eski rollere göre karar veremez.
 */
@Service
public class MemberServiceImpl implements MemberService {
    private static final Map<String, String> SIRALAMA_ALANLARI = Map.of(
            "joinedAt", "m.joinedAt",
            "username", "u.username");

    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final RoomBanRepository engelDeposu;
    private final RoomInviteRepository davetDeposu;
    private final UserRepository kullaniciDeposu;
    private final RoomAccess odaErisimi;
    private final Clock saat;

    public MemberServiceImpl(RoomRepository odaDeposu,
                             RoomMembershipRepository uyelikDeposu,
                             RoomBanRepository engelDeposu,
                             RoomInviteRepository davetDeposu,
                             UserRepository kullaniciDeposu,
                             RoomAccess odaErisimi,
                             Clock saat) {
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.engelDeposu = engelDeposu;
        this.davetDeposu = davetDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.odaErisimi = odaErisimi;
        this.saat = saat;
    }

    @Override
    @Transactional
    public JoinResult join(Long roomId, Long userId, String inviteCode) {
        Room oda = odayiKilitle(roomId);

        Optional<RoomMembership> mevcut = uyelikDeposu.findByRoomIdAndUserId(roomId, userId);
        if (mevcut.isPresent()) {
            return new JoinResult(MemberResponse.from(mevcut.get()), false);
        }
        if (engelDeposu.findByRoomIdAndUserId(roomId, userId).isPresent()) {
            throw new ForbiddenOperationException("Bu odadan çıkarıldınız; engel kaldırılmadan katılamazsınız");
        }
        davetKodunuDenetle(oda, inviteCode);
        if (uyelikDeposu.countByRoomId(roomId) >= oda.getMaxMembers()) {
            throw new ConflictException("Oda dolu");
        }

        User kullanici = kullaniciDeposu.findById(userId)
                .orElseThrow(() -> new InvalidRequestException("Giriş yapan kullanıcı bulunamadı"));
        Instant simdi = Instant.now(saat);
        RoomMembership uyelik = uyelikDeposu.save(new RoomMembership(oda, kullanici, RoomRole.MEMBER, simdi));
        oda.touch(simdi);
        return new JoinResult(MemberResponse.from(uyelik), true);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MemberResponse> findMembers(Long roomId, Long userId, PageQuery sayfa) {
        odaErisimi.requireMember(roomId, userId);
        String siralama = SortParser.toOrderBy(sayfa.sort(), SIRALAMA_ALANLARI, "joinedAt,asc");

        List<MemberResponse> uyeler = uyelikDeposu.findPageByRoomId(roomId, sayfa, siralama).stream()
                .map(MemberResponse::from)
                .toList();
        return PageResponse.of(uyeler, sayfa, uyelikDeposu.countByRoomId(roomId));
    }

    @Override
    @Transactional
    public MemberResponse changeRole(Long roomId, Long targetId, Long userId, MemberPatchRequest istek) {
        odayiKilitle(roomId);
        odaErisimi.requireOwner(roomId, userId);
        RoomMembership hedef = uyeligiBul(roomId, targetId);

        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }
        if (hedef.getRole() == RoomRole.OWNER) {
            throw new InvalidRequestException("Oda sahibinin rolü değiştirilemez");
        }
        if (istek.role() == null || istek.role() == RoomRole.OWNER) {
            throw new InvalidRequestException("Rol MODERATOR veya MEMBER olmalı");
        }

        hedef.setRole(istek.role());
        return MemberResponse.from(hedef);
    }

    @Override
    @Transactional
    public void remove(Long roomId, Long targetId, Long userId) {
        Room oda = odayiKilitle(roomId);

        if (targetId.equals(userId)) {
            ayril(roomId, userId);
        } else {
            cikar(oda, targetId, userId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<BanResponse> findBans(Long roomId, Long userId, PageQuery sayfa) {
        odaErisimi.requireModerator(roomId, userId);

        List<BanResponse> engeller = engelDeposu.findPageByRoomId(roomId, sayfa).stream()
                .map(BanResponse::from)
                .toList();
        return PageResponse.of(engeller, sayfa, engelDeposu.countByRoomId(roomId));
    }

    @Override
    @Transactional
    public void unban(Long roomId, Long targetId, Long userId) {
        odayiKilitle(roomId);
        odaErisimi.requireModerator(roomId, userId);

        RoomBan engel = engelDeposu.findByRoomIdAndUserId(roomId, targetId)
                .orElseThrow(() -> new ResourceNotFoundException("Engel", targetId));
        engelDeposu.delete(engel);
    }

    private void ayril(Long roomId, Long userId) {
        RoomMembership uyelik = odaErisimi.requireMember(roomId, userId);
        if (uyelik.getRole() == RoomRole.OWNER) {
            throw new InvalidRequestException("Oda sahibi odadan ayrılamaz; odayı silmesi gerekir");
        }
        uyelikDeposu.delete(uyelik);
    }

    private void cikar(Room oda, Long targetId, Long userId) {
        RoomMembership cikaran = odaErisimi.requireModerator(oda.getId(), userId);
        RoomMembership hedef = uyeligiBul(oda.getId(), targetId);
        if (hedef.getRole() == RoomRole.OWNER) {
            throw new ForbiddenOperationException("Oda sahibi odadan çıkarılamaz");
        }
        if (hedef.getRole() == RoomRole.MODERATOR && cikaran.getRole() != RoomRole.OWNER) {
            throw new ForbiddenOperationException("Moderatörü yalnız oda sahibi çıkarabilir");
        }

        uyelikDeposu.delete(hedef);
        engelDeposu.save(new RoomBan(oda, hedef.getUser(), Instant.now(saat)));
    }

    // Süresi geçmiş, iptal edilmiş, bilinmeyen ve başka odanın kodu aynı cevabı alır: cevap kod hakkında
    // bilgi vermez.
    private void davetKodunuDenetle(Room oda, String davetKodu) {
        if (oda.getVisibility() == RoomVisibility.PUBLIC) {
            return;
        }
        if (davetKodu == null) {
            throw new ForbiddenOperationException("Özel odaya davet kodu olmadan katılamazsınız");
        }

        Instant simdi = Instant.now(saat);
        boolean gecerli = InviteCode.isWellFormed(davetKodu)
                && davetDeposu.findByRoomIdAndCode(oda.getId(), davetKodu)
                        .filter(davet -> davet.isValidAt(simdi))
                        .isPresent();
        if (!gecerli) {
            throw new InvalidRequestException("Davet kodu geçersiz");
        }
    }

    // Transaction'ın ilk sorgusu olmalı (bkz. findByIdForUpdate).
    private Room odayiKilitle(Long roomId) {
        return odaDeposu.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Oda", roomId));
    }

    private RoomMembership uyeligiBul(Long roomId, Long userId) {
        return uyelikDeposu.findByRoomIdAndUserId(roomId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Oda üyesi", userId));
    }
}
