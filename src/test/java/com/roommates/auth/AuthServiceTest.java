package com.roommates.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

import com.roommates.auth.dto.LoginRequest;
import com.roommates.auth.dto.RegisterRequest;
import com.roommates.common.security.DatabaseUserDetails;
import com.roommates.common.security.TokenService;
import com.roommates.user.Role;
import com.roommates.user.RoleRepository;
import com.roommates.user.User;
import com.roommates.user.UserRepository;
import com.roommates.user.UserUniqueness;

/** Kayıt düz parolayı saklamaz ve yalnız USER rolü verir; token doğrulanan kimliğe yazılır. */
class AuthServiceTest {
    private final AuthenticationManager dogrulayici = mock(AuthenticationManager.class);
    private final TokenService tokenServisi = mock(TokenService.class);
    private final UserRepository kullaniciDeposu = mock(UserRepository.class);
    private final RoleRepository rolDeposu = mock(RoleRepository.class);
    private final PasswordEncoder kodlayici = mock(PasswordEncoder.class);
    private final AuthService servis = new AuthServiceImpl(dogrulayici, tokenServisi, kullaniciDeposu, rolDeposu,
            mock(UserUniqueness.class), kodlayici, Clock.systemUTC(), mock(PlatformTransactionManager.class));

    @Test
    void register_storesTheHashAndGivesOnlyTheUserRole() {
        Role rol = mock(Role.class);
        when(rolDeposu.findByName(Role.USER)).thenReturn(Optional.of(rol));
        when(kodlayici.encode("Parola.2026")).thenReturn("ozet");

        servis.register(new RegisterRequest("deniz", "deniz@ornek.com", "Deniz", "Parola.2026"));

        ArgumentCaptor<User> kaydedilen = ArgumentCaptor.forClass(User.class);
        verify(kullaniciDeposu).save(kaydedilen.capture());
        assertThat(kaydedilen.getValue().getPassword()).isEqualTo("ozet");
        assertThat(kaydedilen.getValue().getRoles()).containsExactly(rol);
        assertThat(kaydedilen.getValue().isEnabled()).isTrue();
    }

    @Test
    void login_issuesTheTokenForTheAuthenticatedId() {
        DatabaseUserDetails kimlik = new DatabaseUserDetails(7L, "deniz", "ozet", true, List.of());
        when(dogrulayici.authenticate(any()))
                .thenReturn(UsernamePasswordAuthenticationToken.authenticated(kimlik, null, List.of()));

        servis.login(new LoginRequest("deniz", "Parola.2026"));

        verify(tokenServisi).issue(7L);
    }

    @Test
    void failedLogin_issuesNoToken() {
        when(dogrulayici.authenticate(any())).thenThrow(new BadCredentialsException("hatalı"));

        assertThatThrownBy(() -> servis.login(new LoginRequest("deniz", "yanlis")))
                .isInstanceOf(BadCredentialsException.class);
        verifyNoInteractions(tokenServisi);
    }
}
