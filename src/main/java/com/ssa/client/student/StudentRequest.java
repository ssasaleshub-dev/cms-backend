package com.ssa.client.student;

import java.math.BigDecimal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

record StudentRequest(@NotBlank @Size(max = 120) String name, @Email @Size(max = 190) String email,
		@Size(max = 40) String phone, @Size(max = 80) String country, @Size(max = 160) String institution,
		@Size(max = 160) String course, @Size(max = 60) String intake,
		@NotNull @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal fee, @NotNull StudentStatus status,
		Long agentId, @Size(max = 2000) String notes) {
}
