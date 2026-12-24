package com.roommates.support;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;

import com.roommates.support.TestUsers.TestUser;

/**
 * Entegrasyon testlerinin tabanı. Bütün sınıflar tek şemayı paylaşır ve veri silinmez;
 * her test kendi verisini rastgele sonekli adlarla kurar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestUsers.class, TestRooms.class})
public abstract class AbstractIT {
    private static final TestDatabase.Schema SEMA = TestDatabase.createSchema();

    protected MockMvcTester mvc;
    protected TestUsers users;
    protected TestRooms rooms;

    @DynamicPropertySource
    static void veritabaniAyarlari(DynamicPropertyRegistry ayarlar) {
        ayarlar.add("spring.datasource.url", SEMA::url);
        ayarlar.add("spring.datasource.username", SEMA::username);
        ayarlar.add("spring.datasource.password", SEMA::password);
    }

    @BeforeEach
    void ortakHazirla(ApplicationContext baglam) {
        mvc = baglam.getBean(MockMvcTester.class);
        users = baglam.getBean(TestUsers.class);
        rooms = baglam.getBean(TestRooms.class);
    }

    /** Kullanıcı adına istek gönderir; {@code body} boşsa ({@code null}) gövdesiz. */
    protected MvcTestResult send(HttpMethod method, TestUser user, String path, String body) {
        var istek = mvc.method(method).uri(path).header(HttpHeaders.AUTHORIZATION, user.bearer());
        if (body != null) {
            istek.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return istek.exchange();
    }

    /** Cevap gövdesinden JSONPath ile değer okur. */
    protected static <T> T read(MvcTestResult result, String jsonPath) {
        return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
                jsonPath);
    }
}
