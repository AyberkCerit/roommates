package com.roommates.user;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.persistence.PersistenceException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.roommates.common.error.ConflictException;
import com.roommates.common.error.DatabaseErrorSummary;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.MemberRemoved;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.common.web.SortParser;
import com.roommates.room.RoomMembershipRepository;
import com.roommates.room.RoomRepository;
import com.roommates.user.dto.UserCreateRequest;
import com.roommates.user.dto.UserPatchRequest;
import com.roommates.user.dto.UserResponse;
import com.roommates.user.dto.UserUpdateRequest;

@Service
public class UserServiceImpl implements UserService {
    private static final Logger logYazici = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final Map<String, String> SIRALAMA_ALANLARI = Map.of(
            "username", "u.username",
            "createdAt", "u.createdAt");

    private final UserRepository kullaniciDeposu;
    private final RoleRepository rolDeposu;
    private final PasswordEncoder parolaSifreleyici;
    private final Clock saat;
    private final UserUniqueness benzersizlik;
    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final ApplicationEventPublisher olayYayinci;

    public UserServiceImpl(UserRepository kullaniciDeposu,
                           RoleRepository rolDeposu,
                           PasswordEncoder parolaSifreleyici,
                           Clock saat,
                           UserUniqueness benzersizlik,
                           RoomRepository odaDeposu,
                           RoomMembershipRepository uyelikDeposu,
                           ApplicationEventPublisher olayYayinci) {
        this.kullaniciDeposu = kullaniciDeposu;
        this.rolDeposu = rolDeposu;
        this.parolaSifreleyici = parolaSifreleyici;
        this.saat = saat;
        this.benzersizlik = benzersizlik;
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.olayYayinci = olayYayinci;
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public PageResponse<UserResponse> findAll(Boolean enabled, PageQuery sayfa) {
        String siralama = SortParser.toOrderBy(sayfa.sort(), SIRALAMA_ALANLARI, "username,asc");
        List<User> kullanicilar = kullaniciDeposu.search(enabled, sayfa, siralama);

        List<UserResponse> cevaplar = new ArrayList<>();
        for (User kullanici : kullanicilar) {
            cevaplar.add(UserResponse.from(kullanici));
        }
        return PageResponse.of(cevaplar, sayfa, kullaniciDeposu.count(enabled));
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public UserResponse findById(Long id) {
        User kullanici = kullaniciyiBul(id);
        return UserResponse.from(kullanici);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse create(UserCreateRequest istek) {
        benzersizlik.checkUsername(istek.username(), null);
        benzersizlik.checkEmail(istek.email(), null);

        Set<Role> roller = rolleriBul(istek.roles());

        boolean aktifMi = true;
        if (istek.enabled() != null) {
            aktifMi = istek.enabled();
        }

        String sifreliParola = parolaSifreleyici.encode(istek.password());

        User yeniKullanici = new User(istek.username(), sifreliParola, istek.email(),
                istek.displayName(), aktifMi, Instant.now(saat));
        yeniKullanici.setRoles(roller);
        kullaniciDeposu.save(yeniKullanici);

        return UserResponse.from(yeniKullanici);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse update(Long id, UserUpdateRequest istek) {
        User kullanici = kullaniciyiBul(id);

        benzersizlik.checkUsername(istek.username(), id);
        benzersizlik.checkEmail(istek.email(), id);
        Set<Role> roller = rolleriBul(istek.roles());

        kullanici.setUsername(istek.username());
        kullanici.setPassword(parolaSifreleyici.encode(istek.password()));
        kullanici.setEmail(istek.email());
        kullanici.setDisplayName(istek.displayName());
        kullanici.setEnabled(istek.enabled());
        kullanici.setRoles(roller);

        User guncel = kullaniciDeposu.update(kullanici);
        return UserResponse.from(guncel);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public UserResponse patch(Long id, UserPatchRequest istek) {
        User kullanici = kullaniciyiBul(id);

        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }

        if (istek.username() != null) {
            benzersizlik.checkUsername(istek.username(), id);
            kullanici.setUsername(istek.username());
        }
        if (istek.password() != null) {
            kullanici.setPassword(parolaSifreleyici.encode(istek.password()));
        }
        if (istek.email() != null) {
            benzersizlik.checkEmail(istek.email(), id);
            kullanici.setEmail(istek.email());
        }
        if (istek.displayName() != null) {
            kullanici.setDisplayName(istek.displayName());
        }
        if (istek.roles() != null) {
            kullanici.setRoles(rolleriBul(istek.roles()));
        }
        if (istek.enabled() != null) {
            kullanici.setEnabled(istek.enabled());
        }

        User guncel = kullaniciDeposu.update(kullanici);
        return UserResponse.from(guncel);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id) {
        // Üyelikler veritabanında basamaklı silinir, yani bu işlem odaların satırlarını değiştirir: önce odalar artan
        // numarayla, sonra kullanıcı kilitlenir. Liste hangi odaların kilitleneceğini bilmek için kilitsiz okunur;
        // READ_COMMITTED sayesinde bu okuma sonrakilerin görüntüsünü dondurmaz. Arada silinen oda atlanır.
        List<Long> kilitlenenler = uyelikDeposu.findRoomIdsByUserId(id);
        for (Long roomId : kilitlenenler) {
            odaDeposu.findByIdForUpdate(roomId);
        }
        User kullanici = kullaniciDeposu.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı", id));

        // Kilitlerden sonraki liste kesindir: yeni bir katılım kullanıcı kilidini bekler. Arada katılınan odanın
        // kilidi artık sıraya uygun alınamaz; kilitsiz silmek yerine istek yinelenir.
        List<Long> odalari = uyelikDeposu.findRoomIdsByUserId(id);
        if (!kilitlenenler.containsAll(odalari)) {
            throw new ConflictException("Kullanıcı bu sırada bir odaya katıldı, yeniden deneyin");
        }

        try {
            kullaniciDeposu.delete(kullanici);
            kullaniciDeposu.flush();
        } catch (DataIntegrityViolationException | PersistenceException hata) {
            logYazici.warn("Kullanıcı silinemedi: id=" + id + " " + DatabaseErrorSummary.of(hata));
            throw new ConflictException("Kullanıcının odası, oturumu veya eklediği video olduğu için silinemez");
        }

        for (Long roomId : odalari) {
            olayYayinci.publishEvent(new RoomEvent(RoomEventType.MEMBER_REMOVED, roomId, Instant.now(saat),
                    new MemberRemoved(id, MemberRemoved.Reason.ACCOUNT_DELETED)));
        }
    }

    // Açılışta giriş yapmış kimse yoktur; bu metoda @PreAuthorize konmaz.
    @Override
    @Transactional
    public void seedDefaultUsers(String adminPassword,
                                 String aysePassword,
                                 String mehmetPassword,
                                 String inactivePassword) {
        ornekKullaniciOlustur("admin", adminPassword, "Yönetici", true, Set.of(Role.USER, Role.ADMIN));
        ornekKullaniciOlustur("ayse", aysePassword, "Ayşe", true, Set.of(Role.USER));
        ornekKullaniciOlustur("mehmet", mehmetPassword, "Mehmet", true, Set.of(Role.USER));
        ornekKullaniciOlustur("pasif", inactivePassword, "Pasif Kullanıcı", false, Set.of(Role.USER));
    }

    private User kullaniciyiBul(Long id) {
        Optional<User> bulunan = kullaniciDeposu.findById(id);
        if (bulunan.isEmpty()) {
            throw new ResourceNotFoundException("Kullanıcı", id);
        }
        return bulunan.get();
    }

    private Set<Role> rolleriBul(Set<String> rolAdlari) {
        Set<Role> roller = new HashSet<>();
        for (String rolAdi : rolAdlari) {
            Optional<Role> bulunan = rolDeposu.findByName(rolAdi);
            if (bulunan.isEmpty()) {
                throw new InvalidRequestException("Bilinmeyen rol: " + rolAdi);
            }
            roller.add(bulunan.get());
        }
        return roller;
    }

    private void ornekKullaniciOlustur(String kullaniciAdi, String parola, String gorunenAd,
                                       boolean aktifMi, Set<String> rolAdlari) {
        // Parolası verilmeyen örnek hesap kurulmaz.
        if (!StringUtils.hasText(parola) || kullaniciDeposu.findByUsername(kullaniciAdi).isPresent()) {
            return;
        }

        // Hesap yeniden adlandırılmış ya da adresiyle başka biri kaydolmuş olabilir; açılış bunun için durmaz.
        String eposta = kullaniciAdi + "@roommates.local";
        if (kullaniciDeposu.findByEmail(eposta).isPresent()) {
            logYazici.warn("Örnek kullanıcı atlandı, e-postası başka bir hesapta: " + kullaniciAdi);
            return;
        }

        String sifreliParola = parolaSifreleyici.encode(parola);
        Instant simdi = Instant.now(saat);

        User yeniKullanici = new User(kullaniciAdi, sifreliParola, eposta, gorunenAd, aktifMi, simdi);
        yeniKullanici.setRoles(rolleriBul(rolAdlari));
        kullaniciDeposu.save(yeniKullanici);
    }
}
