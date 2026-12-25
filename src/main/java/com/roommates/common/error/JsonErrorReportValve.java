package com.roommates.common.error;

import java.io.IOException;
import java.io.Writer;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ErrorReportValve;
import org.apache.coyote.ActionCode;
import org.springframework.http.HttpStatusCode;

import tools.jackson.databind.json.JsonMapper;

/**
 * Tomcat'in uygulamaya ulaştırmadan reddettiği isteklere (bozuk istek satırı, eksik Host) HTML sayfası yerine
 * ortak gövdeyi yazar. İstekten hiçbir şey gövdeye konmaz; yol güvenilir bilinmediği için verilmez.
 */
public class JsonErrorReportValve extends ErrorReportValve {
    private final JsonMapper jsonDonusturucu;
    private final Clock saat;

    public JsonErrorReportValve(JsonMapper jsonDonusturucu, Clock saat) {
        this.jsonDonusturucu = jsonDonusturucu;
        this.saat = saat;
    }

    @Override
    protected void report(Request istek, Response cevap, Throwable hata) {
        int durumKodu = cevap.getStatus();
        // Koşullar üst sınıftakilerle aynıdır: gövdesi yazılmış cevaba dokunulmaz.
        if (durumKodu < 400 || cevap.getContentWritten() > 0 || !cevap.setErrorReported()) {
            return;
        }
        AtomicBoolean yazilabilir = new AtomicBoolean();
        cevap.getCoyoteResponse().action(ActionCode.IS_IO_ALLOWED, yazilabilir);
        if (!yazilabilir.get()) {
            return;
        }

        HttpStatusCode durum = HttpStatusCode.valueOf(durumKodu);
        String mesaj = durum.is5xxServerError() ? "Beklenmeyen bir hata oluştu" : "İstek işlenemedi";
        try {
            cevap.setContentType("application/json");
            cevap.setCharacterEncoding("UTF-8");
            Writer yazici = cevap.getReporter();
            if (yazici != null) {
                yazici.write(jsonDonusturucu.writeValueAsString(
                        ErrorResponse.of(saat, durum, mesaj, null, null)));
                cevap.finishResponse();
            }
        } catch (IOException | IllegalStateException yazilamadi) {
            // İstemci bağlantıyı kapatmış olabilir; yazılacak kimse kalmadı.
        }
    }
}
