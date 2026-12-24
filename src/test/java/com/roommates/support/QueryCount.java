package com.roommates.support;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

/** N+1 testleri için: bir işin veritabanına gönderdiği sorgu sayısı. */
public final class QueryCount {
    private QueryCount() {
    }

    public static long during(EntityManagerFactory fabrika, Runnable is) {
        Statistics istatistik = fabrika.unwrap(SessionFactory.class).getStatistics();
        istatistik.setStatisticsEnabled(true);
        try {
            istatistik.clear();
            is.run();
            return istatistik.getPrepareStatementCount();
        } finally {
            istatistik.setStatisticsEnabled(false);
        }
    }
}
