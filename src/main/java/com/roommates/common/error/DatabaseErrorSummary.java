package com.roommates.common.error;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;

/**
 * Veritabanı hatasının günlüğe yazılabilecek özeti: kısıt adı, SQLState ve sağlayıcı kodu.
 * Veritabanının mesajı çakışan değeri (ör. e-postayı) taşıdığı için alınmaz.
 */
public final class DatabaseErrorSummary {
    private DatabaseErrorSummary() {
    }

    public static String of(Throwable hata) {
        StringBuilder ozet = new StringBuilder();
        for (Throwable neden = hata; neden != null; neden = neden.getCause()) {
            if (neden instanceof ConstraintViolationException ihlal && ihlal.getConstraintName() != null) {
                ozet.append("kısıt=").append(ihlal.getConstraintName()).append(' ');
            }
            if (neden instanceof SQLException sqlHatasi) {
                ozet.append("SQLState=").append(sqlHatasi.getSQLState())
                        .append(" kod=").append(sqlHatasi.getErrorCode());
                break;
            }
        }
        if (ozet.isEmpty()) {
            return hata.getClass().getSimpleName();
        }
        return ozet.toString().strip();
    }
}
