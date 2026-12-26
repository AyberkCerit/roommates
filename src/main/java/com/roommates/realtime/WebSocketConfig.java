package com.roommates.realtime;

import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.util.unit.DataSize;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * STOMP uç noktası ve basit aracı. {@code @EnableWebSocketSecurity} kullanılmaz (D10); yetki iki kesicidedir.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final String[] izinliKaynaklar;
    private final TaskScheduler aracininZamanlayicisi;
    private final StompAuthInterceptor kimlikKesicisi;
    private final RoomSubscriptionInterceptor abonelikKesicisi;
    private final WebSocketSessions baglantilar;
    private final HandshakeCheckInterceptor elSikismaDenetimi;
    private final DataSize gonderimArabellegi;
    private final Duration kalpAtisi;

    public WebSocketConfig(@Value("${roommates.cors.allowed-origins}") List<String> izinliKaynaklar,
                           // Zamanlayıcıyı bu ayarı okuyan yapılandırma açar; döngü olmasın diye tembel.
                           @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler aracininZamanlayicisi,
                           StompAuthInterceptor kimlikKesicisi,
                           RoomSubscriptionInterceptor abonelikKesicisi,
                           WebSocketSessions baglantilar,
                           HandshakeCheckInterceptor elSikismaDenetimi,
                           @Value("${roommates.realtime.send-buffer-size}") DataSize gonderimArabellegi,
                           @Value("${roommates.realtime.heartbeat}") Duration kalpAtisi) {
        this.kalpAtisi = kalpAtisi;
        this.gonderimArabellegi = gonderimArabellegi;
        this.izinliKaynaklar = izinliKaynaklar.toArray(String[]::new);
        this.aracininZamanlayicisi = aracininZamanlayicisi;
        this.kimlikKesicisi = kimlikKesicisi;
        this.abonelikKesicisi = abonelikKesicisi;
        this.baglantilar = baglantilar;
        this.elSikismaDenetimi = elSikismaDenetimi;
    }

    /** Liste boşsa yalnız aynı kaynak ve {@code Origin} göndermeyen istemciler kabul edilir (REST gibi). */
    @Override
    public void registerStompEndpoints(StompEndpointRegistry uclar) {
        uclar.addEndpoint("/ws").setAllowedOrigins(izinliKaynaklar).addInterceptors(elSikismaDenetimi);
        uclar.setErrorHandler(new StompErrorHandler());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry araci) {
        araci.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[] {kalpAtisi.toMillis(), kalpAtisi.toMillis()})
                .setTaskScheduler(aracininZamanlayicisi)
                // Seçici, istemcinin gönderdiği bir ifadeyi sunucuda çalıştırır; kapalı.
                .setSelectorHeaderName(null);
        araci.setApplicationDestinationPrefixes("/app");
        // Her istemci olayları yayınlandığı sırada alır.
        araci.setPreservePublishOrder(true);
    }

    /**
     * Gelen kareler bağlantının kendi iş parçacığında, sırayla işlenir: olay aboneliği durum aboneliğinden önce
     * kaydedilir ve kesicinin reddi ERROR karesi olur. {@code preserveReceiveOrder} sırayı korur ama reddi
     * yalnız günlüğe yazar (kareyle birlikte), istemciye bildirmez.
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration kanal) {
        kanal.executor(new SyncTaskExecutor());
        kanal.interceptors(kimlikKesicisi, abonelikKesicisi);
    }

    /**
     * Giden kareleri yazan iş parçacıkları: her gönderim kendi sanal iş parçacığında. Sabit bir havuzda okumayan
     * birkaç istemci bütün odaları bekletirdi. Sıra istemci başına korunur ({@code setPreservePublishOrder}).
     * Verilmezse Boot {@code @Scheduled} havuzunu seçer ve yavaş bir istemci çalışma sayaçlarını durdururdu.
     */
    @Bean
    public SimpleAsyncTaskExecutor stompOutboundExecutor() {
        SimpleAsyncTaskExecutor yurutucu = new SimpleAsyncTaskExecutor("ws-out-");
        yurutucu.setVirtualThreads(true);
        return yurutucu;
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration kanal) {
        kanal.executor(stompOutboundExecutor());
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration tasima) {
        // Yazamayan istemci bırakılır; gelen kare en çok 8 KB.
        tasima.setMessageSizeLimit(8 * 1024)
                .setSendTimeLimit(10_000)
                .setSendBufferSizeLimit(Math.toIntExact(gonderimArabellegi.toBytes()))
                .addDecoratorFactory(baglantilar);
    }
}
