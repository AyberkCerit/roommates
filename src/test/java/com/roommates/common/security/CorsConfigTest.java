package com.roommates.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;

class CorsConfigTest {
    @Test
    void emptyList_allowsNoOrigin() {
        CorsConfiguration kurallar = new CorsConfig().corsConfigurationSource(List.of())
                .getCorsConfiguration(new MockHttpServletRequest("GET", "/api/rooms"));

        assertThat(kurallar).isNotNull();
        assertThat(kurallar.checkOrigin("http://localhost:5173")).isNull();
    }
}
