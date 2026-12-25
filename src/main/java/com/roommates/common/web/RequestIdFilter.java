package com.roommates.common.web;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Her isteğe bir kimlik verir: cevapta {@code X-Request-Id} başlığı, günlükte {@code requestId}. Güvenlik
 * filtrelerinden önce çalışır; 401 ve 403 cevapları da kimliği taşır.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Request-Id";

    private static final String GUNLUK_ANAHTARI = "requestId";
    private static final String ISTEK_NITELIGI = RequestIdFilter.class.getName() + ".kimlik";
    // İstemcinin değeri günlüğe ve cevaba yazılır; yalnız bu dar biçim kabul edilir.
    private static final Pattern GECERLI = Pattern.compile("[A-Za-z0-9-]{1,64}");

    // Sunucunun /error yönlendirmesinde yazılan satırlar da aynı kimliği taşısın.
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest istek, HttpServletResponse cevap, FilterChain zincir)
            throws ServletException, IOException {
        String kimlik = (String) istek.getAttribute(ISTEK_NITELIGI);
        if (kimlik == null) {
            kimlik = kimlikSec(istek.getHeader(HEADER));
            istek.setAttribute(ISTEK_NITELIGI, kimlik);
        }
        cevap.setHeader(HEADER, kimlik);
        MDC.put(GUNLUK_ANAHTARI, kimlik);
        try {
            zincir.doFilter(istek, cevap);
        } finally {
            MDC.remove(GUNLUK_ANAHTARI);
        }
    }

    private static String kimlikSec(String gelen) {
        if (gelen != null && GECERLI.matcher(gelen).matches()) {
            return gelen;
        }
        return UUID.randomUUID().toString();
    }
}
