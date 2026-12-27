package com.roommates.user;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.AccountAccessEnded;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.common.web.SortParser;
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
    private final LastAdminGuard yoneticiKorumasi;
    private final UserEraser kullaniciSilici;
    private final ApplicationEventPublisher olayYayinci;
    // Parola hesabı sıra bekleyebilir; kullanıcı yazan işlemler özeti bu transaction'lardan önce hesaplar.
    private final TransactionTemplate yazmaIslemi;
    private final TransactionTemplate yoneticiIslemi;

    public UserServiceImpl(UserRepository kullaniciDeposu,
                           RoleRepository rolDeposu,
                           PasswordEncoder parolaSifreleyici,
                           Clock saat,
                           UserUniqueness benzersizlik,
                           LastAdminGuard yoneticiKorumasi,
                           UserEraser kullaniciSilici,
                           ApplicationEventPublisher olayYayinci,
                           PlatformTransactionManager islemYoneticisi) {
        this.kullaniciDeposu = kullaniciDeposu;
        this.rolDeposu = rolDeposu;
        this.parolaSifreleyici = parolaSifreleyici;
        this.saat = saat;
        this.benzersizlik = benzersizlik;
        this.yoneticiKorumasi = yoneticiKorumasi;
        this.kullaniciSilici = kullaniciSilici;
        this.olayYayinci = olayYayinci;
        this.yazmaIslemi = new TransactionTemplate(islemYoneticisi);
        this.yoneticiIslemi = new TransactionTemplate(islemYoneticisi);
        this.yoneticiIslemi.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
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
    public UserResponse create(UserCreateRequest istek) {
        String sifreliParola = parolaSifreleyici.encode(istek.password());
        return yazmaIslemi.execute(durum -> olustur(istek, sifreliParola));
    }

    private UserResponse olustur(UserCreateRequest istek, String sifreliParola) {
        benzersizlik.checkUsername(istek.username(), null);
        benzersizlik.checkEmail(istek.email(), null);

        Set<Role> roller = rolleriBul(istek.roles());

        boolean aktifMi = true;
        if (istek.enabled() != null) {
            aktifMi = istek.enabled();
        }

        User yeniKullanici = new User(istek.username(), sifreliParola, istek.email(),
                istek.displayName(), aktifMi, Instant.now(saat));
        yeniKullanici.setRoles(roller);
        kullaniciDeposu.save(yeniKullanici);

        return UserResponse.from(yeniKullanici);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse update(Long id, UserUpdateRequest istek) {
        String sifreliParola = parolaSifreleyici.encode(istek.password());
        return yoneticiIslemi.execute(durum -> degistir(id, istek, sifreliParola));
    }

    private UserResponse degistir(Long id, UserUpdateRequest istek, String sifreliParola) {
        if (!istek.enabled() || !istek.roles().contains(Role.ADMIN)) {
            yoneticiKorumasi.requireAnotherAdmin(id);
        }
        User kullanici = kullaniciyiBul(id);

        benzersizlik.checkUsername(istek.username(), id);
        benzersizlik.checkEmail(istek.email(), id);
        Set<Role> roller = rolleriBul(istek.roles());

        devreDisiKalirsaDuyur(kullanici, istek.enabled());
        kullanici.setUsername(istek.username());
        kullanici.setPassword(sifreliParola);
        kullanici.setEmail(istek.email());
        kullanici.setDisplayName(istek.displayName());
        kullanici.setEnabled(istek.enabled());
        kullanici.setRoles(roller);

        User guncel = kullaniciDeposu.update(kullanici);
        return UserResponse.from(guncel);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse patch(Long id, UserPatchRequest istek) {
        String sifreliParola = istek.password() == null ? null : parolaSifreleyici.encode(istek.password());
        return yoneticiIslemi.execute(durum -> alanlariDegistir(id, istek, sifreliParola));
    }

    private UserResponse alanlariDegistir(Long id, UserPatchRequest istek, String sifreliParola) {
        if (Boolean.FALSE.equals(istek.enabled())
                || istek.roles() != null && !istek.roles().contains(Role.ADMIN)) {
            yoneticiKorumasi.requireAnotherAdmin(id);
        }
        User kullanici = kullaniciyiBul(id);

        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }

        if (istek.username() != null) {
            benzersizlik.checkUsername(istek.username(), id);
            kullanici.setUsername(istek.username());
        }
        if (sifreliParola != null) {
            kullanici.setPassword(sifreliParola);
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
            devreDisiKalirsaDuyur(kullanici, istek.enabled());
            kullanici.setEnabled(istek.enabled());
        }

        User guncel = kullaniciDeposu.update(kullanici);
        return UserResponse.from(guncel);
    }

    // Transaction'ı UserEraser açar.
    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public void delete(Long id) {
        kullaniciSilici.erase(id);
    }

    // Açılışta giriş yapmış kimse yoktur; bu metoda @PreAuthorize konmaz.
    // Özet burada transaction içindedir: açılışta bir kez, tek bağlantıyla ve başkasının beklediği satır
    // kilitlenmeden çalışır.
    @Override
    @Transactional
    public void seedDefaultUsers(String adminPassword,
                                 String aysePassword,
                                 String mehmetPassword,
                                 String inactivePassword) {
        yoneticiAdiniDenetle();
        ornekKullaniciOlustur("admin", adminPassword, "Yönetici", true, Set.of(Role.USER, Role.ADMIN));
        ornekKullaniciOlustur("ayse", aysePassword, "Ayşe", true, Set.of(Role.USER));
        ornekKullaniciOlustur("mehmet", mehmetPassword, "Mehmet", true, Set.of(Role.USER));
        ornekKullaniciOlustur("pasif", inactivePassword, "Pasif Kullanıcı", false, Set.of(Role.USER));
    }

    // "admin" adıyla ilk açılıştan önce başkası kaydolabilir; o zaman yönetici kurulmaz ve bu görülmelidir.
    private void yoneticiAdiniDenetle() {
        Optional<User> yonetici = kullaniciDeposu.findByUsernameWithRoles("admin");
        if (yonetici.isPresent() && yonetici.get().getRoles().stream()
                .noneMatch(rol -> rol.getName().equals(Role.ADMIN))) {
            logYazici.warn("\"admin\" adlı hesap ROLE_ADMIN taşımıyor; bu adla yönetici kurulmaz.");
        }
    }

    // Açık bağlantılar kapansın; yalnız etkin hesap pasifleşirse.
    private void devreDisiKalirsaDuyur(User kullanici, boolean aktifOlacak) {
        if (kullanici.isEnabled() && !aktifOlacak) {
            olayYayinci.publishEvent(new AccountAccessEnded(kullanici.getId()));
        }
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
