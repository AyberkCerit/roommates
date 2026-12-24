package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;

import org.hibernate.PropertyValueException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class DatabaseErrorSummaryTest {
    private static final String DEGER = "gizli@example.com";

    @Test
    void constraintViolation_givesNameAndCodesWithoutMessage() {
        SQLException sql = new SQLException("Duplicate entry '" + DEGER + "'", "23000", 1062);
        Throwable hata = new DataIntegrityViolationException("x",
                new ConstraintViolationException(sql.getMessage(), sql, "users.uk_email"));

        assertThat(DatabaseErrorSummary.of(hata))
                .isEqualTo("kısıt=users.uk_email SQLState=23000 kod=1062");
    }

    @Test
    void errorWithoutConstraint_givesCodes() {
        SQLException sql = new SQLException("Data too long: " + DEGER, "22001", 1406);

        assertThat(DatabaseErrorSummary.of(new DataIntegrityViolationException("x", sql)))
                .isEqualTo("SQLState=22001 kod=1406");
    }

    @Test
    void propertyValueError_givesCauseChainEntityAndPropertyWithoutMessage() {
        Throwable hata = new DataIntegrityViolationException(DEGER,
                new PropertyValueException(DEGER, "com.roommates.user.User", "email"));

        assertThat(DatabaseErrorSummary.of(hata)).isEqualTo(
                "DataIntegrityViolationException <- PropertyValueException(com.roommates.user.User.email)");
    }

    @Test
    void errorWithoutSqlCause_givesClassName() {
        assertThat(DatabaseErrorSummary.of(new DataIntegrityViolationException(DEGER)))
                .isEqualTo("DataIntegrityViolationException");
    }
}
