package com.roommates.common.security;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.roommates.common.web.RequestIdFilter;

@Configuration
public class CorsConfig {
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${roommates.cors.allowed-origins}") List<String> izinliKaynaklar) {
        CorsConfiguration kurallar = new CorsConfiguration();
        kurallar.setAllowedOrigins(izinliKaynaklar);
        kurallar.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        kurallar.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
        kurallar.setExposedHeaders(List.of(RequestIdFilter.HEADER));

        UrlBasedCorsConfigurationSource kaynak = new UrlBasedCorsConfigurationSource();
        kaynak.registerCorsConfiguration("/**", kurallar);
        return kaynak;
    }
}
