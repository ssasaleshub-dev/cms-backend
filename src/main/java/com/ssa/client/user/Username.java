package com.ssa.client.user;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@NotNull
@Pattern(regexp = "[A-Za-z0-9._-]{3,40}")
@ReportAsSingleViolation
@Constraint(validatedBy = {})
@Target({ ElementType.FIELD, ElementType.PARAMETER })
@Retention(RetentionPolicy.RUNTIME)
@interface Username {

	String message() default "Use 3 to 40 letters, numbers, dots, dashes or underscores";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
