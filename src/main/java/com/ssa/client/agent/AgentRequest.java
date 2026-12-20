package com.ssa.client.agent;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record AgentRequest(@NotBlank @Size(max = 120) String name, @Size(max = 160) String company,
		@Email @Size(max = 190) String email, @Size(max = 40) String phone, @Size(max = 500) String address,
		@NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal commissionRate,
		@NotNull Boolean active, @Size(max = 2000) String notes) {
}
