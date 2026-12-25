package com.roommates.support;

import java.util.List;

import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/** Bir günlük dalını TRACE'e açar ve kapanana kadar konsol yerine belleğe yazar. */
public final class CapturedLogs implements AutoCloseable {
    private final Logger gunluk;
    private final Level eskiDuzey;
    private final ListAppender<ILoggingEvent> kayitlar = new ListAppender<>() {
        @Override
        protected void append(ILoggingEvent olay) {
            // MDC ilk okunduğunda kopyalanır; istek bittikten sonra okunursa boş kalırdı.
            olay.prepareForDeferredProcessing();
            super.append(olay);
        }
    };

    public CapturedLogs(String gunlukAdi) {
        gunluk = (Logger) LoggerFactory.getLogger(gunlukAdi);
        eskiDuzey = gunluk.getLevel();
        kayitlar.start();
        gunluk.addAppender(kayitlar);
        gunluk.setAdditive(false);
        gunluk.setLevel(Level.TRACE);
    }

    public List<String> messages() {
        return events().stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    public List<ILoggingEvent> events() {
        return List.copyOf(kayitlar.list);
    }

    @Override
    public void close() {
        gunluk.setLevel(eskiDuzey);
        gunluk.setAdditive(true);
        gunluk.detachAppender(kayitlar);
    }
}
