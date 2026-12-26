package com.roommates.realtime;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.security.CurrentUser;
import com.roommates.room.RoomAccess;

/**
 * Adı geçmeyen her şey reddedilir. Abonelik yalnız aşağıdaki üç hedefedir (joker yok); oda hedefleri o anki
 * üyelik ister. İstemciden SEND yalnız {@code /app/rooms/{id}/playback} adresine kabul edilir (yetkiyi servis oda
 * kilidi altında denetler; ret bağlantıyı kapatmaz): aracı adresine ({@code /topic}, {@code /queue},
 * {@code /user}) gönderilen kare sahte olay olurdu.
 */
@Component
public class RoomSubscriptionInterceptor implements ChannelInterceptor {
    private static final String KENDI_HATA_KUYRUGU = "/user/queue/errors";
    private static final Pattern ODA_HEDEFI =
            Pattern.compile("(?:/topic/rooms/([1-9]\\d{0,17})/events|/app/rooms/([1-9]\\d{0,17})/state)");
    private static final Pattern OYNATMA_KOMUTU = Pattern.compile("/app/rooms/[1-9]\\d{0,17}/playback");

    private final RoomAccess odaErisimi;
    private final TransactionTemplate okuma;

    private final WebSocketSessions baglantilar;

    public RoomSubscriptionInterceptor(RoomAccess odaErisimi,
                                       PlatformTransactionManager islemYoneticisi,
                                       WebSocketSessions baglantilar) {
        this.baglantilar = baglantilar;
        this.odaErisimi = odaErisimi;
        this.okuma = new TransactionTemplate(islemYoneticisi);
        this.okuma.setReadOnly(true);
    }

    @Override
    public Message<?> preSend(Message<?> kare, MessageChannel kanal) {
        SimpMessageHeaderAccessor basliklar =
                MessageHeaderAccessor.getAccessor(kare, SimpMessageHeaderAccessor.class);
        SimpMessageType tur = basliklar.getMessageType();
        if (tur == SimpMessageType.SUBSCRIBE) {
            String abonelik = abonelikNumarasi(basliklar);
            aboneligiDenetle(basliklar, abonelik);
        } else if (tur == SimpMessageType.UNSUBSCRIBE) {
            abonelikNumarasi(basliklar);
        } else if (tur == SimpMessageType.DISCONNECT) {
            // Kapanışta Spring'in ürettiği DISCONNECT'te bağlantı artık defterde değildir.
            baglantilar.disconnecting(basliklar.getSessionId());
        } else if (tur == SimpMessageType.MESSAGE) {
            gonderimiDenetle(basliklar.getDestination());
        } else if (tur != SimpMessageType.CONNECT && tur != SimpMessageType.HEARTBEAT) {
            throw new StompRefusedException(StompRefusedException.IZIN_YOK);
        }
        return kare;
    }

    // Kabul edilen abonelik, aracı onu kaydettikten (ya da sildikten) sonra deftere yazılır: çevrimiçi sayılan
    // bağlantı olayları alır.
    @Override
    public void postSend(Message<?> kare, MessageChannel kanal, boolean gonderildi) {
        SimpMessageHeaderAccessor basliklar =
                MessageHeaderAccessor.getAccessor(kare, SimpMessageHeaderAccessor.class);
        SimpMessageType tur = basliklar.getMessageType();
        if (tur == SimpMessageType.DISCONNECT) {
            baglantilar.disconnected(basliklar.getSessionId());
        } else if (!baglantilar.isOpen(basliklar.getSessionId())) {
            // Bağlantı kare işlenirken bırakıldı: Spring'in DISCONNECT'i aracıya kayıttan önce ulaşmış olabilir ve
            // bir daha gelmez. Kayıt yapıldıktan sonra aynısı gönderilir.
            kanal.send(ayrilma(basliklar.getSessionId()));
        } else if (tur == SimpMessageType.UNSUBSCRIBE) {
            baglantilar.unsubscribe(basliklar.getSessionId(), basliklar.getSubscriptionId());
        } else if (tur == SimpMessageType.SUBSCRIBE) {
            String hedef = basliklar.getDestination();
            Matcher oda = ODA_HEDEFI.matcher(hedef);
            // /app aboneliğini aracı tutmaz.
            if (KENDI_HATA_KUYRUGU.equals(hedef) || oda.matches() && oda.group(1) != null) {
                Long roomId = KENDI_HATA_KUYRUGU.equals(hedef) ? null : Long.valueOf(oda.group(1));
                baglantilar.subscribed(basliklar.getSessionId(), basliklar.getSubscriptionId(), roomId);
            }
        }
    }

    private static Message<byte[]> ayrilma(String sessionId) {
        SimpMessageHeaderAccessor basliklar = SimpMessageHeaderAccessor.create(SimpMessageType.DISCONNECT);
        basliklar.setSessionId(sessionId);
        return MessageBuilder.createMessage(new byte[0], basliklar.getMessageHeaders());
    }

    private static void gonderimiDenetle(String hedef) {
        if (hedef == null || !OYNATMA_KOMUTU.matcher(hedef).matches()) {
            throw new StompRefusedException(StompRefusedException.IZIN_YOK);
        }
    }

    // Spring id'siz kareyi cevapsız bırakır ve bütün başlıklarıyla ERROR olarak günlüğe yazar.
    private static String abonelikNumarasi(SimpMessageHeaderAccessor basliklar) {
        String abonelik = basliklar.getSubscriptionId();
        if (abonelik == null) {
            throw new StompRefusedException("Abonelik için id başlığı gerekli");
        }
        return abonelik;
    }

    private void aboneligiDenetle(SimpMessageHeaderAccessor basliklar, String abonelik) {
        String hedef = basliklar.getDestination();
        Matcher oda = ODA_HEDEFI.matcher(hedef == null ? "" : hedef);
        boolean hataKuyrugu = KENDI_HATA_KUYRUGU.equals(hedef);
        if (!hataKuyrugu && !oda.matches()) {
            throw new StompRefusedException(StompRefusedException.IZIN_YOK);
        }
        // Üyelik sorgusundan önce: sınırı aşan istemci veritabanını yormasın.
        baglantilar.subscribe(basliklar.getSessionId(), abonelik);
        if (hataKuyrugu) {
            return;
        }
        Long roomId = Long.valueOf(oda.group(1) != null ? oda.group(1) : oda.group(2));
        Long userId = CurrentUser.id((Authentication) basliklar.getUser());
        try {
            okuma.executeWithoutResult(durum -> odaErisimi.requireMember(roomId, userId));
        } catch (ResourceNotFoundException | ForbiddenOperationException hata) {
            // REST'teki metnin aynısı: olmayan oda 404, üye olunmayan oda 403.
            throw new StompRefusedException(hata.getMessage());
        }
    }
}
