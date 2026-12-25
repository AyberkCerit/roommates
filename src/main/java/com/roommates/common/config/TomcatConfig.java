package com.roommates.common.config;

import java.time.Clock;

import org.apache.catalina.core.StandardHost;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.roommates.common.error.JsonErrorReportValve;

import tools.jackson.databind.json.JsonMapper;

@Configuration
public class TomcatConfig {
    // Boot'un eklediği HTML yazan valve'den sonra eklenir; içte kaldığı için cevabı ilk o yazar.
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> jsonHataSayfasi(JsonMapper jsonDonusturucu,
                                                                                     Clock saat) {
        return fabrika -> fabrika.addContextCustomizers(baglam -> {
            StandardHost sunucu = (StandardHost) baglam.getParent();
            // Boot kendi valve'ini eklemediğinde (ör. hata sayfası stack trace içerecek biçimde ayarlanırsa)
            // Tomcat açılışta varsayılan valve'i en içe ekler; sınıf adı bunu önler.
            sunucu.setErrorReportValveClass(JsonErrorReportValve.class.getName());
            sunucu.getPipeline().addValve(new JsonErrorReportValve(jsonDonusturucu, saat));
        });
    }
}
