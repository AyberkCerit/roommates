package com.roommates.study;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/**
 * {@link StudyTicker}'ı bir öncekinin bitişinden sabit bir süre sonra çalıştırır. Cron, saat geri alınınca geri
 * alınan süre kadar dururdu. {@code roommates.study.tick-delay} değeri {@code -} ise kendiliğinden çalışmaz;
 * {@code @Scheduled} bunu yalnız cron için anlar.
 */
@Component
public class StudyTickSchedule implements SchedulingConfigurer {
    private static final String KAPALI = "-";

    private final StudyTicker ticker;
    private final String aralik;

    public StudyTickSchedule(StudyTicker ticker, @Value("${roommates.study.tick-delay}") String aralik) {
        this.ticker = ticker;
        this.aralik = aralik;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        if (!KAPALI.equals(aralik)) {
            registrar.addFixedDelayTask(ticker::tick, DurationStyle.detectAndParse(aralik));
        }
    }
}
