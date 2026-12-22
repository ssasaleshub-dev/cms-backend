package com.ssa.client.user;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A new password. BCrypt cannot use more than 72 bytes. */
@NotBlank
@Size(min = AuthService.MIN_PASSWORD, max = 72)
@ReportAsSingleViolation
@Constraint(validatedBy = {})
@Target({ ElementType.FIELD, ElementType.PARAMETER })
@Retention(RetentionPolicy.RUNTIME)
@interface Password {

	String message() default "Use at least 10 characters";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
