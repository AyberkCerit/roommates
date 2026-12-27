package com.roommates.common.web;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.roommates.common.error.ErrorResponseWriter;

/**
 * İstek gövdesi en çok 1 MB'dır (SRS §4.4): yoksa boyu sınırsız bir JSON listesi doğrulamadan önce belleğe
 * alınır. Bildirilen uzunluk okunmadan, bildirilmeyen (chunked) gövde okunurken denetlenir. Güvenlik
 * filtrelerinden sonra çalışır; cevap CORS başlıklarını taşır ve kimliksiz istek korunan yolda 401 alır.
 */
@Component
@Order(0)
public class RequestSizeFilter extends OncePerRequestFilter {
    static final long SINIR = 1024 * 1024;

    private final ErrorResponseWriter hataYazici;

    public RequestSizeFilter(ErrorResponseWriter hataYazici) {
        this.hataYazici = hataYazici;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest istek, HttpServletResponse cevap, FilterChain zincir)
            throws ServletException, IOException {
        if (istek.getContentLengthLong() > SINIR) {
            hataYazici.write(cevap, HttpStatus.CONTENT_TOO_LARGE, new RequestTooLargeException().getMessage(),
                    istek.getRequestURI());
            return;
        }
        zincir.doFilter(new SinirliIstek(istek), cevap);
    }

    private static final class SinirliIstek extends HttpServletRequestWrapper {
        private ServletInputStream akis;

        private SinirliIstek(HttpServletRequest istek) {
            super(istek);
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (akis == null) {
                akis = new SinirliAkis(super.getInputStream());
            }
            return akis;
        }
    }

    private static final class SinirliAkis extends ServletInputStream {
        private final ServletInputStream kaynak;
        private long okunan;

        private SinirliAkis(ServletInputStream kaynak) {
            this.kaynak = kaynak;
        }

        @Override
        public int read() throws IOException {
            int bayt = kaynak.read();
            say(bayt < 0 ? 0 : 1);
            return bayt;
        }

        @Override
        public int read(byte[] tampon, int baslangic, int uzunluk) throws IOException {
            int adet = kaynak.read(tampon, baslangic, uzunluk);
            say(Math.max(adet, 0));
            return adet;
        }

        private void say(int adet) throws RequestTooLargeException {
            okunan += adet;
            if (okunan > SINIR) {
                throw new RequestTooLargeException();
            }
        }

        @Override
        public boolean isFinished() {
            return kaynak.isFinished();
        }

        @Override
        public boolean isReady() {
            return kaynak.isReady();
        }

        @Override
        public void setReadListener(ReadListener dinleyici) {
            kaynak.setReadListener(dinleyici);
        }

        @Override
        public int available() throws IOException {
            return kaynak.available();
        }

        @Override
        public void close() throws IOException {
            kaynak.close();
        }
    }
}
