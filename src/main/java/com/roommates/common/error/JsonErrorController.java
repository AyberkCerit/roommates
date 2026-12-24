package com.roommates.common.error;

import java.io.IOException;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Hidden;

/** Controller'a ulaşmadan (ör. güvenlik filtresinde) çıkan hataları ortak gövdeyle yazar. */
@RestController
@Hidden
public class JsonErrorController implements ErrorController {
    private final ErrorResponseWriter hataYazici;

    public JsonErrorController(ErrorResponseWriter hataYazici) {
        this.hataYazici = hataYazici;
    }

    @RequestMapping("/error")
    public void hatayiYaz(HttpServletRequest istek, HttpServletResponse cevap) throws IOException {
        Integer durumKodu = (Integer) istek.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        if (durumKodu == null) {
            // Sunucu yönlendirmedi, istemci /error yolunu kendisi çağırdı.
            hataYazici.write(cevap, HttpStatus.NOT_FOUND, "Yol bulunamadı", istek.getRequestURI());
            return;
        }

        HttpStatus durum = HttpStatus.resolve(durumKodu);
        if (durum == null) {
            durum = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String yol = (String) istek.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        hataYazici.write(cevap, durum, mesajSec(durum), yol);
    }

    // Hatanın kendi metni iç ayrıntı taşıyabilir; gövdeye konmaz.
    private String mesajSec(HttpStatus durum) {
        if (durum.is5xxServerError()) {
            return "Beklenmeyen bir hata oluştu";
        }
        if (durum == HttpStatus.NOT_FOUND) {
            return "Yol bulunamadı";
        }
        return "İstek işlenemedi";
    }
}
