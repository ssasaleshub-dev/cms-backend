package com.ssa.client.payment;

import java.time.LocalDate;
import java.util.List;

import com.ssa.client.document.DocumentService;
import com.ssa.client.document.DocumentService.DocumentView;
import com.ssa.client.payment.PaymentService.PaymentMode;
import com.ssa.client.payment.PaymentService.PaymentPage;
import com.ssa.client.payment.PaymentService.PaymentRequest;
import com.ssa.client.payment.PaymentService.PaymentType;
import com.ssa.client.payment.PaymentService.PaymentView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/payments")
class PaymentController {

	record PaymentDetail(PaymentView payment, List<DocumentView> documents) {
	}

	record CancelRequest(@NotBlank(message = "Give a reason") @Size(min = 3, max = 300) String reason) {
	}

	private final PaymentService payments;

	private final DocumentService documents;

	PaymentController(PaymentService payments, DocumentService documents) {
		this.payments = payments;
		this.documents = documents;
	}

	@GetMapping
	PaymentPage list(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) PaymentType type,
			@RequestParam(required = false) PaymentMode mode, @RequestParam(required = false) Long accountId,
			@RequestParam(required = false) Long studentId, @RequestParam(required = false) Long collegeId,
			@RequestParam(required = false) Long agentId, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "false") boolean cancelled,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return payments.list(q, type, mode, accountId, studentId, collegeId, agentId, from, to, cancelled, page,
				size);
	}

	@GetMapping("/{id}")
	@Transactional(readOnly = true)
	public PaymentDetail get(@PathVariable Long id) {
		return new PaymentDetail(payments.get(id), documents.forPayment(id));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	PaymentView create(@Valid @RequestBody PaymentRequest body) {
		return payments.create(body);
	}

	@PostMapping("/{id}/cancel")
	@PreAuthorize("hasRole('ADMIN')")
	PaymentView cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest body) {
		return payments.cancel(id, body.reason());
	}

	@PostMapping("/{id}/documents")
	@ResponseStatus(HttpStatus.CREATED)
	DocumentView upload(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
		return documents.uploadForPayment(id, file);
	}

}
