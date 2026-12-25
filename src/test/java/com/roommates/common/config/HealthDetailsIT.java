package com.roommates.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;

/** dev profilindeki sağlık ayarı ({@code when-authorized}); test yapılandırması aynı değeri kullanır. */
class HealthDetailsIT extends AbstractIT {

    @Test
    void healthDetails_areShownToAdminOnly() {
        MvcTestResult yonetici = send(HttpMethod.GET, users.admin(), "/actuator/health", null);
        MvcTestResult kullanici = send(HttpMethod.GET, users.create(), "/actuator/health", null);

        assertThat(yonetici).hasStatusOk();
        assertThat(AbstractIT.<Map<String, Object>>read(yonetici, "$")).containsKey("components");
        assertThat(kullanici).hasStatusOk();
        assertThat(AbstractIT.<Map<String, Object>>read(kullanici, "$")).doesNotContainKeys("components", "details");
    }
}
