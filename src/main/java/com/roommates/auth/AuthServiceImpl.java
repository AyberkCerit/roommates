package com.roommates.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.account.dto.MeResponse;
import com.roommates.auth.dto.LoginRequest;
import com.roommates.auth.dto.RegisterRequest;
import com.roommates.auth.dto.TokenResponse;
import com.roommates.common.security.DatabaseUserDetails;
import com.roommates.common.security.TokenService;
import com.roommates.user.Role;
import com.roommates.user.RoleRepository;
import com.roommates.user.User;
import com.roommates.user.UserRepository;
import com.roommates.user.UserUniqueness;

@Service
public class AuthServiceImpl implements AuthService {
    private final AuthenticationManager kimlikDogrulayici;
    private final TokenService tokenServisi;
    private final UserRepository kullaniciDeposu;
    private final RoleRepository rolDeposu;
    private final UserUniqueness benzersizlik;
    private final PasswordEncoder parolaSifreleyici;
    private final Clock saat;
    private final TransactionTemplate islem;

    public AuthServiceImpl(AuthenticationManager kimlikDogrulayici,
                           TokenService tokenServisi,
                           UserRepository kullaniciDeposu,
                           RoleRepository rolDeposu,
                           UserUniqueness benzersizlik,
                           PasswordEncoder parolaSifreleyici,
                           Clock saat,
                           PlatformTransactionManager islemYoneticisi) {
        this.kimlikDogrulayici = kimlikDogrulayici;
        this.tokenServisi = tokenServisi;
        this.kullaniciDeposu = kullaniciDeposu;
        this.rolDeposu = rolDeposu;
        this.benzersizlik = benzersizlik;
        this.parolaSifreleyici = parolaSifreleyici;
        this.saat = saat;
        this.islem = new TransactionTemplate(islemYoneticisi);
    }

    // Parola transaction'dan önce hesaplanır: sırasını bekleyen istek veritabanı bağlantısı tutmaz.
    @Override
    public MeResponse register(RegisterRequest istek) {
        String sifreliParola = parolaSifreleyici.encode(istek.password());
        return islem.execute(durum -> kaydet(istek, sifreliParola));
    }

    private MeResponse kaydet(RegisterRequest istek, String sifreliParola) {
        benzersizlik.checkUsername(istek.username(), null);
        benzersizlik.checkEmail(istek.email(), null);

        Role kullaniciRolu = rolDeposu.findByName(Role.USER).orElseThrow();
        User yeniKullanici = new User(istek.username(), sifreliParola,
                istek.email(), istek.displayName(), true, Instant.now(saat));
        yeniKullanici.setRoles(new HashSet<>(Set.of(kullaniciRolu)));
        kullaniciDeposu.save(yeniKullanici);

        return MeResponse.from(yeniKullanici);
    }

    @Override
    public TokenResponse login(LoginRequest istek) {
        Authentication giris = kimlikDogrulayici.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(istek.username(), istek.password()));

        // Ad bu arada başka hesaba geçmiş olabilir; kullanıcı adla yeniden aranmaz.
        DatabaseUserDetails dogrulanan = (DatabaseUserDetails) giris.getPrincipal();
        return tokenServisi.issue(dogrulanan.getId());
    }
}
