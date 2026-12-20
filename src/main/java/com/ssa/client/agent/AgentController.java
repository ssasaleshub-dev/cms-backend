package com.ssa.client.agent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.ssa.client.common.ApiException;
import com.ssa.client.common.PageResponse;
import com.ssa.client.common.Text;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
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
@RequestMapping("/api/agents")
class AgentController {

	record AgentView(Long id, String name, String company, String email, String phone, String address,
			BigDecimal commissionRate, boolean active, String notes, Instant createdAt) {

		static AgentView of(Agent a) {
			return new AgentView(a.getId(), a.getName(), a.getCompany(), a.getEmail(), a.getPhone(), a.getAddress(),
					a.getCommissionRate(), a.isActive(), a.getNotes(), a.getCreatedAt());
		}

	}

	record AgentOption(Long id, String name, String company) {
	}

	private final AgentRepository agents;

	AgentController(AgentRepository agents) {
		this.agents = agents;
	}

	@GetMapping
	PageResponse<AgentView> list(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(agents.search(Text.lower(q), PageResponse.request(page, size)), AgentView::of);
	}

	/** Active agents for drop-down lists. */
	@GetMapping("/options")
	List<AgentOption> options() {
		return agents.findByActiveTrueOrderByName()
			.stream()
			.map(a -> new AgentOption(a.getId(), a.getName(), a.getCompany()))
			.toList();
	}

	@GetMapping("/{id}")
	AgentView get(@PathVariable Long id) {
		return AgentView.of(find(id));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	AgentView create(@Valid @RequestBody AgentRequest body) {
		return save(new Agent(), body);
	}

	@PutMapping("/{id}")
	AgentView update(@PathVariable Long id, @Valid @RequestBody AgentRequest body) {
		return save(find(id), body);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable Long id) {
		Agent agent = find(id);
		try {
			agents.delete(agent);
		}
		catch (DataIntegrityViolationException e) {
			throw ApiException.conflict("This agent has students or commissions. Mark the agent inactive instead.");
		}
	}

	private AgentView save(Agent agent, AgentRequest body) {
		agent.update(body);
		return AgentView.of(agents.save(agent));
	}

	private Agent find(Long id) {
		return agents.findById(id).orElseThrow(() -> ApiException.notFound("Agent"));
	}

}
