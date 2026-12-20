package com.ssa.client.commission;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.ssa.client.commission.CommissionService.CommissionView;
import com.ssa.client.commission.CommissionService.StatusTotal;
import com.ssa.client.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Everyone signed in can see commissions. Only administrators can change them. */
@RestController
@RequestMapping("/api/commissions")
class CommissionController {

	record CreateRequest(@NotNull Long studentId,
			@DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal rate, LocalDate dueDate,
			@Size(max = 2000) String notes) {
	}

	record EditRequest(@NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal rate,
			LocalDate dueDate, @Size(max = 2000) String notes) {
	}

	record PayRequest(@NotNull @PastOrPresent LocalDate paidDate, @Size(max = 120) String paymentReference) {
	}

	private final CommissionService service;

	CommissionController(CommissionService service) {
		this.service = service;
	}

	@GetMapping
	PageResponse<CommissionView> list(@RequestParam(defaultValue = "") String q,
			@RequestParam(required = false) CommissionStatus status, @RequestParam(required = false) Long agentId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return service.search(q, status, agentId, page, size);
	}

	@GetMapping("/totals")
	List<StatusTotal> totals(@RequestParam(required = false) Long agentId) {
		return service.totals(agentId);
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.CREATED)
	CommissionView create(@Valid @RequestBody CreateRequest body) {
		return service.create(body.studentId(), body.rate(), body.dueDate(), body.notes());
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	CommissionView edit(@PathVariable Long id, @Valid @RequestBody EditRequest body) {
		return service.change(id, c -> c.edit(body.rate(), body.dueDate(), body.notes()));
	}

	@PostMapping("/{id}/approve")
	@PreAuthorize("hasRole('ADMIN')")
	CommissionView approve(@PathVariable Long id) {
		return service.change(id, Commission::approve);
	}

	@PostMapping("/{id}/pay")
	@PreAuthorize("hasRole('ADMIN')")
	CommissionView pay(@PathVariable Long id, @Valid @RequestBody PayRequest body) {
		return service.change(id, c -> c.pay(body.paidDate(), body.paymentReference()));
	}

	@PostMapping("/{id}/cancel")
	@PreAuthorize("hasRole('ADMIN')")
	CommissionView cancel(@PathVariable Long id) {
		return service.change(id, Commission::cancel);
	}

}
