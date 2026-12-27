package com.roommates.room;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ConflictException;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.MemberRemoved;
import com.roommates.common.event.MembersChanged;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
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

    private final RoomMembershipRepository uyelikDeposu;
    private final RoomBanRepository engelDeposu;
    private final RoomInviteRepository davetDeposu;
    private final UserRepository kullaniciDeposu;
    private final RoomAccess odaErisimi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;
    private final OnlineMembers cevrimiciler;

    public MemberServiceImpl(RoomMembershipRepository uyelikDeposu,
                             RoomBanRepository engelDeposu,
                             RoomInviteRepository davetDeposu,
                             UserRepository kullaniciDeposu,
                             RoomAccess odaErisimi,
                             ApplicationEventPublisher olayYayinci,
                             Clock saat,
                             OnlineMembers cevrimiciler) {
        this.cevrimiciler = cevrimiciler;
        this.uyelikDeposu = uyelikDeposu;
        this.engelDeposu = engelDeposu;
        this.davetDeposu = davetDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.odaErisimi = odaErisimi;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    @Override
    @Transactional
    public JoinResult join(Long roomId, Long userId, String inviteCode) {
        Room oda = odaErisimi.lockRoom(roomId);

        Optional<RoomMembership> mevcut = uyelikDeposu.findByRoomIdAndUserId(roomId, userId);
        if (mevcut.isPresent()) {
            return new JoinResult(yanit(roomId, mevcut.get()), false);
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
        yayinla(RoomEventType.MEMBERS_CHANGED, roomId, new MembersChanged(userId));
        return new JoinResult(yanit(roomId, uyelik), true);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MemberResponse> findMembers(Long roomId, Long userId, PageQuery sayfa) {
        odaErisimi.requireMember(roomId, userId);
        String siralama = SortParser.toOrderBy(sayfa.sort(), SIRALAMA_ALANLARI, "joinedAt,asc");

        Set<Long> cevrimiciUyeler = cevrimiciler.onlineUserIds(roomId);
        List<MemberResponse> uyeler = uyelikDeposu.findPageByRoomId(roomId, sayfa, siralama).stream()
                .map(uyelik -> MemberResponse.from(uyelik, cevrimiciUyeler.contains(uyelik.getUser().getId())))
                .toList();
        return PageResponse.of(uyeler, sayfa, uyelikDeposu.countByRoomId(roomId));
    }

    @Override
    @Transactional(readOnly = true)
    public MemberResponse findMember(Long roomId, Long targetId, Long userId) {
        odaErisimi.requireMember(roomId, userId);
        return yanit(roomId, uyeligiBul(roomId, targetId));
    }

    @Override
    @Transactional
    public MemberResponse changeRole(Long roomId, Long targetId, Long userId, MemberPatchRequest istek) {
        odaErisimi.lockRoom(roomId);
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

        if (hedef.getRole() != istek.role()) {
            hedef.setRole(istek.role());
            yayinla(RoomEventType.MEMBERS_CHANGED, roomId, new MembersChanged(targetId));
        }
        return yanit(roomId, hedef);
    }

    @Override
    @Transactional
    public void remove(Long roomId, Long targetId, Long userId) {
        Room oda = odaErisimi.lockRoom(roomId);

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
        odaErisimi.lockRoom(roomId);
        odaErisimi.requireModerator(roomId, userId);

        RoomBan engel = engelDeposu.findByRoomIdAndUserId(roomId, targetId)
                .orElseThrow(() -> new ResourceNotFoundException("Engel", targetId));
        engelDeposu.delete(engel);
    }

    private MemberResponse yanit(Long roomId, RoomMembership uyelik) {
        return MemberResponse.from(uyelik,
                cevrimiciler.onlineUserIds(roomId).contains(uyelik.getUser().getId()));
    }

    private void ayril(Long roomId, Long userId) {
        RoomMembership uyelik = odaErisimi.requireMember(roomId, userId);
        if (uyelik.getRole() == RoomRole.OWNER) {
            throw new InvalidRequestException("Oda sahibi odadan ayrılamaz; odayı silmesi gerekir");
        }
        uyelikDeposu.delete(uyelik);
        yayinla(RoomEventType.MEMBER_REMOVED, roomId, new MemberRemoved(userId, MemberRemoved.Reason.LEFT));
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
        // Çıkarılanın ürettiği kodlar onunla başkalarını (ya da ikinci bir hesabını) içeri almasın.
        davetDeposu.revokeByRoomIdAndCreatorId(oda.getId(), targetId);
        yayinla(RoomEventType.MEMBER_REMOVED, oda.getId(),
                new MemberRemoved(targetId, MemberRemoved.Reason.REMOVED));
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

    private void yayinla(RoomEventType tur, Long roomId, Object govde) {
        olayYayinci.publishEvent(new RoomEvent(tur, roomId, Instant.now(saat), govde));
    }

    private RoomMembership uyeligiBul(Long roomId, Long userId) {
        return uyelikDeposu.findByRoomIdAndUserId(roomId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Oda üyesi", userId));
    }
}
