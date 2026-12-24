package com.roommates.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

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
}
