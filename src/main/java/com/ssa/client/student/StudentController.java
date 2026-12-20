package com.ssa.client.student;

import com.ssa.client.common.PageResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

@RestController
@RequestMapping("/api/students")
class StudentController {

	private final StudentService service;

	StudentController(StudentService service) {
		this.service = service;
	}

	@GetMapping
	PageResponse<StudentView> list(@RequestParam(defaultValue = "") String q,
			@RequestParam(required = false) StudentStatus status, @RequestParam(required = false) Long agentId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return service.search(q, status, agentId, page, size);
	}

	@GetMapping("/{id}")
	StudentView get(@PathVariable Long id) {
		return service.get(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	StudentView create(@Valid @RequestBody StudentRequest body) {
		return service.create(body);
	}

	@PutMapping("/{id}")
	StudentView update(@PathVariable Long id, @Valid @RequestBody StudentRequest body) {
		return service.update(id, body);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable Long id) {
		service.delete(id);
	}

}
