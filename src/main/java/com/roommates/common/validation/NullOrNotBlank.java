package com.roommates.common.validation;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;

/** PATCH alanı: gönderilmeyebilir ({@code null}), gönderildiyse boş veya yalnız boşluk olamaz. */
@Documented
@Target({FIELD, METHOD, PARAMETER, RECORD_COMPONENT, ANNOTATION_TYPE})
@Retention(RUNTIME)
@Constraint(validatedBy = {})
// \S yalnız ASCII boşluklarını tanır; javaWhitespace, @NotBlank'in kullandığı tanımdır.
@Pattern(regexp = "(?s).*\\P{javaWhitespace}.*")
@ReportAsSingleViolation
public @interface NullOrNotBlank {
    String message() default "boş olamaz";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
