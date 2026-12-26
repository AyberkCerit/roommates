package com.roommates.realtime;

import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.web.bind.annotation.ControllerAdvice;

import com.roommates.common.error.ConflictException;
import com.roommates.common.error.DatabaseErrorSummary;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.realtime.dto.StompErrorResponse;

/**
 * STOMP mesajlarının ve durum aboneliğinin hataları: yalnız gönderen bağlantıya, REST'teki kod ve metinle.
 * Bağlantı kapanmaz.
 */
@ControllerAdvice
public class StompExceptionAdvice {
    private static final Logger logYazici = LoggerFactory.getLogger(StompExceptionAdvice.class);

    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse notFound(ResourceNotFoundException hata) {
        return cevap(HttpStatus.NOT_FOUND, hata.getMessage());
    }

    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse forbidden(ForbiddenOperationException hata) {
        return cevap(HttpStatus.FORBIDDEN, hata.getMessage());
    }

    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse invalid(InvalidRequestException hata) {
        return cevap(HttpStatus.BAD_REQUEST, hata.getMessage());
    }

    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse conflict(ConflictException hata) {
        return cevap(HttpStatus.CONFLICT, hata.getMessage());
    }

    // Çözücünün mesajı gönderilen gövdeyi taşır; yazılmaz.
    @MessageExceptionHandler({MessageConversionException.class, MethodArgumentNotValidException.class})
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse unreadable() {
        return cevap(HttpStatus.BAD_REQUEST, "İstek gövdesi okunamadı");
    }

    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse busy(ConcurrencyFailureException hata) {
        logYazici.warn("Kilit çakışması (STOMP): {}", DatabaseErrorSummary.of(hata));
        return cevap(HttpStatus.CONFLICT, "Kayıt şu anda başka bir işlemle değişiyor, yeniden deneyin");
    }

    // REST'teki ayrım: kısıt ihlali 409, diğer veri hataları (kesilen ya da aralık dışı değer) 500.
    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse integrity(DataIntegrityViolationException hata) {
        for (Throwable neden = hata; neden != null; neden = neden.getCause()) {
            if (neden instanceof ConstraintViolationException) {
                logYazici.warn("Veritabanı kural hatası (STOMP): {}", DatabaseErrorSummary.of(hata));
                return cevap(HttpStatus.CONFLICT, "Kayıt mevcut verilerle çakışıyor");
            }
        }
        return unexpected(hata);
    }

    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public StompErrorResponse unexpected(Exception hata) {
        // Veritabanının mesajı reddedilen değeri taşıyabilir; yığın izi yalnız diğer hatalarda yazılır.
        if (hata instanceof DataAccessException) {
            logYazici.error("Veritabanı hatası (STOMP): {}", DatabaseErrorSummary.of(hata));
        } else {
            logYazici.error("Beklenmeyen hata (STOMP)", hata);
        }
        return cevap(HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu");
    }

    private static StompErrorResponse cevap(HttpStatus durum, String mesaj) {
        return new StompErrorResponse(durum.value(), mesaj);
    }
}
