package com.ssa.client.student;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.ssa.client.common.PageResponse;
import com.ssa.client.document.DocumentService;
import com.ssa.client.document.DocumentService.DocumentType;
import com.ssa.client.document.DocumentService.DocumentView;
import com.ssa.client.payment.PaymentService;
import com.ssa.client.payment.PaymentService.PaymentView;
import com.ssa.client.student.StudentService.StudentData;
import com.ssa.client.student.StudentService.StudentRequest;
import com.ssa.client.student.StudentService.StudentRow;
import com.ssa.client.student.StudentService.Summary;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/students")
class StudentController {

	record StudentDetail(StudentRow student, String address, String notes, String createdBy,
			OffsetDateTime createdAt, Summary summary, List<PaymentView> payments, List<DocumentView> documents) {
	}

	private final StudentService students;

	private final PaymentService payments;

	private final DocumentService documents;

	StudentController(StudentService students, PaymentService payments, DocumentService documents) {
		this.students = students;
		this.payments = payments;
		this.documents = documents;
	}

	@GetMapping
	PageResponse<StudentRow> list(@RequestParam(defaultValue = "") String q,
			@RequestParam(required = false) Long collegeId, @RequestParam(required = false) Long courseId,
			@RequestParam(required = false) Long agentId, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return students.search(q, collegeId, courseId, agentId, from, to, page, size);
	}

	@GetMapping("/{id}")
	@Transactional(readOnly = true)
	public StudentDetail get(@PathVariable Long id) {
		StudentRow row = students.row(id);
		StudentData data = students.data(id);
		return new StudentDetail(row, data.address(), data.notes(), data.createdBy(), data.createdAt(),
				students.summary(id, row.totalFee()), payments.forStudent(id), documents.forStudent(id));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	StudentRow create(@Valid @RequestBody StudentRequest body) {
		return students.create(body);
	}

	@PutMapping("/{id}")
	StudentRow update(@PathVariable Long id, @Valid @RequestBody StudentRequest body) {
		return students.update(id, body);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable Long id) {
		students.delete(id);
	}

	@PostMapping("/{id}/documents")
	@ResponseStatus(HttpStatus.CREATED)
	DocumentView upload(@PathVariable Long id, @RequestParam DocumentType docType,
			@RequestParam("file") MultipartFile file) {
		return documents.uploadForStudent(id, docType, file);
	}

}
