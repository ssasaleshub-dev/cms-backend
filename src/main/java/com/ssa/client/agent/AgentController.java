package com.ssa.client.agent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ssa.client.audit.AuditService;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agents")
class AgentController {

	record AgentView(Long id, String name, String company, String phone, String email, String address, boolean active,
			String notes) {
	}

	record AgentRequest(@NotBlank @Size(max = 120) String name, @Size(max = 160) String company,
			@Size(max = 20) String phone, @Email @Size(max = 190) String email, @Size(max = 500) String address,
			@NotNull Boolean active, @Size(max = 2000) String notes) {
	}

	private static final String SELECT = "select id, name, company, phone, email, address, active, notes from agent";

	private final JdbcClient jdbc;

	private final AuditService audit;

	AgentController(JdbcClient jdbc, AuditService audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	@GetMapping
	@Transactional(readOnly = true)
	public List<AgentView> list() {
		return jdbc.sql(SELECT + " order by active desc, lower(name)").query(AgentView.class).list();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	public AgentView create(@Valid @RequestBody AgentRequest body) {
		Long id = jdbc.sql("""
				insert into agent (name, company, phone, email, address, active, notes, created_at)
				values (:name, :company, :phone, :email, :address, :active, :notes, now()) returning id
				""").params(params(body)).query(Long.class).single();
		AgentView row = find(id);
		audit.record("CREATE", "AGENT", id, "Added agent " + row.name(), null, row);
		return row;
	}

	@PutMapping("/{id}")
	@Transactional
	public AgentView update(@PathVariable Long id, @Valid @RequestBody AgentRequest body) {
		AgentView before = find(id);
		Map<String, Object> params = params(body);
		params.put("id", id);
		jdbc.sql("""
				update agent set name = :name, company = :company, phone = :phone, email = :email, address = :address,
				active = :active, notes = :notes where id = :id
				""").params(params).update();
		AgentView after = find(id);
		audit.record("UPDATE", "AGENT", id, "Edited agent " + after.name(), before, after);
		return after;
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Transactional
	public void delete(@PathVariable Long id) {
		AgentView before = find(id);
		boolean used = jdbc.sql("""
				select exists (select 1 from student where agent_id = :id) or exists (select 1 from payment where agent_id = :id)
				""").param("id", id).query(Boolean.class).single();
		if (used) {
			throw ApiException.conflict("This agent has admissions or payments. Mark the agent inactive instead.");
		}
		jdbc.sql("delete from agent where id = :id").param("id", id).update();
		audit.record("DELETE", "AGENT", id, "Deleted agent " + before.name(), before, null);
	}

	private static Map<String, Object> params(AgentRequest body) {
		Map<String, Object> params = new HashMap<>();
		params.put("name", body.name().strip());
		params.put("company", Text.clean(body.company()));
		params.put("phone", Text.clean(body.phone()));
		params.put("email", Text.clean(body.email()));
		params.put("address", Text.clean(body.address()));
		params.put("active", body.active());
		params.put("notes", Text.clean(body.notes()));
		return params;
	}

	private AgentView find(Long id) {
		return jdbc.sql(SELECT + " where id = :id")
			.param("id", id)
			.query(AgentView.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Agent"));
	}

}
