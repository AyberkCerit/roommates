package com.roommates.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTest {
    private final RequestIdFilter filtre = new RequestIdFilter();
    private final List<String> gorulen = new ArrayList<>();
    private final FilterChain zincir = (istek, cevap) -> gorulen.add(MDC.get("requestId"));

    @Test
    void errorDispatch_keepsTheSameId_andTheContextIsCleared() throws Exception {
        var istek = new MockHttpServletRequest("GET", "/api/rooms");
        var cevap = new MockHttpServletResponse();

        assertThatThrownBy(() -> filtre.doFilter(istek, cevap, (i, c) -> {
            gorulen.add(MDC.get("requestId"));
            throw new ServletException("patladı");
        })).isInstanceOf(ServletException.class);
        assertThat(MDC.get("requestId")).isNull();

        istek.setDispatcherType(DispatcherType.ERROR);
        istek.setAttribute("jakarta.servlet.error.request_uri", "/api/rooms");
        filtre.doFilter(istek, cevap, zincir);

        assertThat(gorulen).hasSize(2).containsOnly(cevap.getHeader("X-Request-Id"));
        assertThat(MDC.get("requestId")).isNull();
    }
}
