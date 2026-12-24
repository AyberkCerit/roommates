package com.roommates.common.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    private final JsonAuthenticationEntryPoint girisHatasiYazici;
    private final JsonAccessDeniedHandler yetkiHatasiYazici;
    private final UserJwtAuthenticationConverter kimlikDonusturucu;

    public SecurityConfig(JsonAuthenticationEntryPoint girisHatasiYazici,
                          JsonAccessDeniedHandler yetkiHatasiYazici,
                          UserJwtAuthenticationConverter kimlikDonusturucu) {
        this.girisHatasiYazici = girisHatasiYazici;
        this.yetkiHatasiYazici = yetkiHatasiYazici;
        this.kimlikDonusturucu = kimlikDonusturucu;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable());

        http.formLogin(form -> form.disable());

        http.sessionManagement(oturum -> oturum.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        http.cors(Customizer.withDefaults());

        http.oauth2ResourceServer(kaynakSunucu -> kaynakSunucu
                .jwt(jwt -> jwt.jwtAuthenticationConverter(kimlikDonusturucu))
                .authenticationEntryPoint(girisHatasiYazici)
                .accessDeniedHandler(yetkiHatasiYazici));
        http.exceptionHandling(hata -> hata
                .authenticationEntryPoint(girisHatasiYazici)
                .accessDeniedHandler(yetkiHatasiYazici));

        http.authorizeHttpRequests(kurallar -> kurallar

                .requestMatchers("/error").permitAll()
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/actuator/info").permitAll()

                .requestMatchers("/actuator/**").hasAuthority("ROLE_ADMIN")

                .requestMatchers("/api/users/**").hasAuthority("ROLE_ADMIN")

                .requestMatchers("/api/**").authenticated()

                .anyRequest().denyAll());

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService kullaniciBulucu,
                                                       PasswordEncoder parolaSifreleyici) {
        DaoAuthenticationProvider girisDenetleyici = new DaoAuthenticationProvider(kullaniciBulucu);
        girisDenetleyici.setPasswordEncoder(parolaSifreleyici);

        // Spring pasifliğe paroladan önce bakar; o sırada parolayı bilmeyen de hesabın varlığını öğrenirdi.
        girisDenetleyici.setPreAuthenticationChecks(kullanici -> { });
        girisDenetleyici.setPostAuthenticationChecks(new AccountStatusUserDetailsChecker());
        return new ProviderManager(girisDenetleyici);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }
}
