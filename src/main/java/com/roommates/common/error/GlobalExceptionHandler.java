package com.roommates.common.error;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.util.ClassUtils;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.roommates.common.web.RequestTooLargeException;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final String DESTEKLENMEYEN_TUR = "İstek gövdesinin içerik türü desteklenmiyor";
    private static final List<MediaType> JSON_TURLERI =
            List.of(MediaType.APPLICATION_JSON, new MediaType("application", "*+json"));
    private static final Logger logYazici = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Clock saat;
    private final AuthenticationEntryPoint girisHatasiYazici;
    private final AccessDeniedHandler yetkiHatasiYazici;

    public GlobalExceptionHandler(Clock saat,
                                  AuthenticationEntryPoint girisHatasiYazici,
                                  AccessDeniedHandler yetkiHatasiYazici) {
        this.saat = saat;
        this.girisHatasiYazici = girisHatasiYazici;
        this.yetkiHatasiYazici = yetkiHatasiYazici;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> bulunamadiHatasiniYakala(ResourceNotFoundException hata,
                                                                  HttpServletRequest istek) {
        return cevapOlustur(HttpStatus.NOT_FOUND, hata.getMessage(), istek);
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorResponse> gecersizIstekHatasiniYakala(InvalidRequestException hata,
                                                                     HttpServletRequest istek) {
        return cevapOlustur(HttpStatus.BAD_REQUEST, hata.getMessage(), istek);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> cakismaHatasiniYakala(ConflictException hata,
                                                               HttpServletRequest istek) {
        return cevapOlustur(HttpStatus.CONFLICT, hata.getMessage(), istek);
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    public ResponseEntity<ErrorResponse> yasakIslemHatasiniYakala(ForbiddenOperationException hata,
                                                                  HttpServletRequest istek) {
        return cevapOlustur(HttpStatus.FORBIDDEN, hata.getMessage(), istek);
    }

    @ExceptionHandler(DailyLimitExceededException.class)
    public ResponseEntity<ErrorResponse> sinirHatasiniYakala(DailyLimitExceededException hata,
                                                             HttpServletRequest istek) {
        return cevapOlustur(HttpStatus.TOO_MANY_REQUESTS, hata.getMessage(), istek);
    }

    // Nedenin mesajı model sunucusunun cevabını taşıyabilir; günlüğe yalnız sınıf adı yazılır.
    @ExceptionHandler(CoachUnavailableException.class)
    public ResponseEntity<ErrorResponse> kocHatasiniYakala(CoachUnavailableException hata,
                                                           HttpServletRequest istek) {
        logYazici.warn("Dil modeli kullanılamadı: " + istek.getMethod() + " " + istek.getRequestURI() + " "
                + NestedExceptionUtils.getMostSpecificCause(hata).getClass().getSimpleName());
        return cevapOlustur(HttpStatus.SERVICE_UNAVAILABLE, hata.getMessage(), istek);
    }

    // Sorgu dizesi controller parametreleri okunurken çözülür. Hatanın metni gönderilen değeri taşır; gövdeye
    // ve günlüğe yazılmaz.
    @ExceptionHandler(InvalidParameterException.class)
    public ResponseEntity<ErrorResponse> parametreHatasiniYakala(InvalidParameterException hata,
                                                                 HttpServletRequest istek) {
        // Spring MVC, form POST'unun gövdesini okurken onu parametrelerden kurar (ServletServerHttpRequest);
        // bozuk form gövdesi bu yüzden buraya düşer. Sorun parametre değil, desteklenmeyen içerik türüdür.
        if (formGonderimiMi(istek)) {
            return cevapOlustur(HttpStatus.UNSUPPORTED_MEDIA_TYPE, DESTEKLENMEYEN_TUR, istek);
        }
        return cevapOlustur(HttpStatus.valueOf(hata.getErrorCode()), "İstek parametreleri okunamadı", istek);
    }

    private boolean formGonderimiMi(HttpServletRequest istek) {
        String tur = istek.getContentType();
        return HttpMethod.POST.matches(istek.getMethod()) && tur != null
                && tur.startsWith(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
    }

    // Spring, DELETE isteğinde okuyamadığı içerik türünü 415 yerine "gövde yok" sayar (SRS §4.4).
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException hata,
                                                                  HttpHeaders basliklar, HttpStatusCode durum,
                                                                  WebRequest istek) {
        if (govdeCokBuyukMu(hata)) {
            return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).contentType(MediaType.APPLICATION_JSON)
                    .body(ErrorResponse.of(saat, HttpStatus.CONTENT_TOO_LARGE,
                            new RequestTooLargeException().getMessage(), istekYolunuBul(istek), null));
        }
        if (istek instanceof ServletWebRequest web && jsonOlmayanSilmeGovdesi(web.getRequest())) {
            return handleExceptionInternal(new HttpMediaTypeNotSupportedException(DESTEKLENMEYEN_TUR), null,
                    basliklar, HttpStatus.UNSUPPORTED_MEDIA_TYPE, istek);
        }
        return super.handleHttpMessageNotReadable(hata, basliklar, durum, istek);
    }

    private boolean govdeCokBuyukMu(Throwable hata) {
        for (Throwable neden = hata; neden != null; neden = neden.getCause()) {
            if (neden instanceof RequestTooLargeException) {
                return true;
            }
        }
        return false;
    }

    private boolean jsonOlmayanSilmeGovdesi(HttpServletRequest istek) {
        String tur = istek.getContentType();
        return HttpMethod.DELETE.matches(istek.getMethod()) && tur != null
                && JSON_TURLERI.stream().noneMatch(json -> json.includes(MediaType.parseMediaType(tur)));
    }

    // Controller ve servisten çıkan güvenlik hataları, filtreden çıkanlarla aynı yazıcılardan geçer.
    @ExceptionHandler(AccessDeniedException.class)
    public void yetkiHatasiniYakala(AccessDeniedException hata,
                                    HttpServletRequest istek,
                                    HttpServletResponse cevap) throws IOException, ServletException {
        yetkiHatasiYazici.handle(istek, cevap, hata);
    }

    @ExceptionHandler(AuthenticationException.class)
    public void kimlikHatasiniYakala(AuthenticationException hata,
                                     HttpServletRequest istek,
                                     HttpServletResponse cevap) throws IOException, ServletException {
        girisHatasiYazici.commence(istek, cevap, hata);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> veritabaniHatasiniYakala(DataIntegrityViolationException hata,
                                                                  HttpServletRequest istek) {
        String ayrinti = istek.getMethod() + " " + istek.getRequestURI() + " " + DatabaseErrorSummary.of(hata);
        if (kisitIhlaliMi(hata)) {
            logYazici.warn("Veritabanı kural hatası: " + ayrinti);
            return cevapOlustur(HttpStatus.CONFLICT, "Kayıt mevcut verilerle çakışıyor", istek);
        }
        // Yığın izi yazılmaz: veritabanının mesajı reddedilen değeri taşıyabilir.
        logYazici.error("Veritabanı hatası: " + ayrinti);
        return cevapOlustur(HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu", istek);
    }

    // Hibernate yalnız benzersizlik, yabancı anahtar, not null ve check ihlallerine bu türü verir.
    private boolean kisitIhlaliMi(Throwable hata) {
        for (Throwable neden = hata; neden != null; neden = neden.getCause()) {
            if (neden instanceof ConstraintViolationException) {
                return true;
            }
        }
        return false;
    }

    // Deadlock, kilit bekleme süresi veya okunduktan sonra silinen satırı yazma (ör. hesap silinirken parola
    // değiştirme): transaction geri alınmıştır, istek yeniden denenebilir.
    @ExceptionHandler({PessimisticLockingFailureException.class, OptimisticLockingFailureException.class})
    public ResponseEntity<ErrorResponse> kilitHatasiniYakala(ConcurrencyFailureException hata,
                                                             HttpServletRequest istek) {
        logYazici.warn("Kilit çakışması: " + istek.getMethod() + " " + istek.getRequestURI()
                + " " + DatabaseErrorSummary.of(hata) + varlikAdi(hata));
        return cevapOlustur(HttpStatus.CONFLICT,
                "Kayıt şu anda başka bir işlemle değişiyor, yeniden deneyin", istek);
    }

    // Bayat yazmada gerçek bir programlama hatası bulunabilsin diye varlığın adı yazılır; numarası yazılmaz.
    private String varlikAdi(ConcurrencyFailureException hata) {
        if (hata instanceof ObjectOptimisticLockingFailureException bayat && bayat.getPersistentClassName() != null) {
            return " varlık=" + ClassUtils.getShortName(bayat.getPersistentClassName());
        }
        return "";
    }

    // AuthenticationServiceException kimliğin değil sunucunun hatasıdır (ör. girişte veritabanı kapalı).
    @ExceptionHandler({Exception.class, AuthenticationServiceException.class})
    public ResponseEntity<ErrorResponse> beklenmeyenHatayiYakala(Exception hata,
                                                                 HttpServletRequest istek) {
        logYazici.error("Beklenmeyen hata: " + istek.getMethod() + " " + istek.getRequestURI(), hata);
        return cevapOlustur(HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu", istek);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException hata,
                                                                  HttpHeaders basliklar,
                                                                  HttpStatusCode durum,
                                                                  WebRequest istek) {
        List<FieldErrorItem> alanHatalari = new ArrayList<>();
        for (FieldError alanHatasi : hata.getBindingResult().getFieldErrors()) {
            String alanAdi = alanHatasi.getField();
            String alanMesaji = alanHatasi.getDefaultMessage();
            alanHatalari.add(new FieldErrorItem(alanAdi, alanMesaji));
        }

        ErrorResponse cevap = ErrorResponse.of(saat, durum, "İstek doğrulanamadı",
                istekYolunuBul(istek), alanHatalari);

        return super.handleExceptionInternal(hata, cevap, basliklar, durum, istek);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception hata,
                                                             Object springinCevabi,
                                                             HttpHeaders basliklar,
                                                             HttpStatusCode durum,
                                                             WebRequest istek) {
        String mesaj = turkceMesajSec(hata, springinCevabi, durum);
        ErrorResponse cevap = ErrorResponse.of(saat, durum, mesaj, istekYolunuBul(istek), null);

        // Tür açıkça yazılır; yoksa Accept'i JSON içermeyen istemcide (ör. 406) gövde yazılamaz. Spring'in
        // başlıkları (Allow, Accept) korunur.
        HttpHeaders jsonBasliklari = new HttpHeaders();
        jsonBasliklari.addAll(basliklar);
        jsonBasliklari.setContentType(MediaType.APPLICATION_JSON);

        return super.handleExceptionInternal(hata, cevap, jsonBasliklari, durum, istek);
    }

    private String turkceMesajSec(Exception hata, Object springinCevabi, HttpStatusCode durum) {
        if (hata instanceof HttpMessageNotReadableException) {
            return "İstek gövdesi okunamadı";
        }

        if (hata instanceof MethodArgumentTypeMismatchException) {
            MethodArgumentTypeMismatchException turHatasi = (MethodArgumentTypeMismatchException) hata;
            return turHatasi.getName() + " parametresi geçersiz";
        }

        if (hata instanceof MissingServletRequestParameterException) {
            MissingServletRequestParameterException eksikParametre = (MissingServletRequestParameterException) hata;
            return eksikParametre.getParameterName() + " parametresi eksik";
        }

        if (hata instanceof HttpRequestMethodNotSupportedException) {
            return "Bu yol için HTTP metodu desteklenmiyor";
        }

        if (hata instanceof HttpMediaTypeNotAcceptableException) {
            return "İstenen yanıt türü desteklenmiyor";
        }

        if (hata instanceof HttpMediaTypeNotSupportedException) {
            return DESTEKLENMEYEN_TUR;
        }

        if (hata instanceof NoResourceFoundException) {
            return "Yol bulunamadı";
        }

        if (durum.is5xxServerError()) {
            logYazici.error("Sunucu hatası", hata);
            return "Beklenmeyen bir hata oluştu";
        }

        if (springinCevabi instanceof ProblemDetail) {
            ProblemDetail springAciklamasi = (ProblemDetail) springinCevabi;
            if (springAciklamasi.getDetail() != null) {
                return springAciklamasi.getDetail();
            }
        }
        return hata.getMessage();
    }

    private ResponseEntity<ErrorResponse> cevapOlustur(HttpStatus durum,
                                                       String mesaj,
                                                       HttpServletRequest istek) {
        ErrorResponse cevap = ErrorResponse.of(saat, durum, mesaj, istek.getRequestURI(), null);
        return ResponseEntity.status(durum).contentType(MediaType.APPLICATION_JSON).body(cevap);
    }

    private String istekYolunuBul(WebRequest istek) {
        ServletWebRequest servletIstegi = (ServletWebRequest) istek;
        return servletIstegi.getRequest().getRequestURI();
    }
}
