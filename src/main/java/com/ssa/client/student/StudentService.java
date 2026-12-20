package com.ssa.client.student;

import java.util.Objects;
import java.util.Optional;

import com.ssa.client.agent.Agent;
import com.ssa.client.agent.AgentRepository;
import com.ssa.client.commission.Commission;
import com.ssa.client.commission.CommissionRepository;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.PageResponse;
import com.ssa.client.common.Text;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class StudentService {

	private final StudentRepository students;

	private final AgentRepository agents;

	private final CommissionRepository commissions;

	StudentService(StudentRepository students, AgentRepository agents, CommissionRepository commissions) {
		this.students = students;
		this.agents = agents;
		this.commissions = commissions;
	}

	@Transactional(readOnly = true)
	public PageResponse<StudentView> search(String q, StudentStatus status, Long agentId, int page, int size) {
		return PageResponse.of(students.search(Text.lower(q), status, agentId, PageResponse.request(page, size)),
				StudentView::of);
	}

	@Transactional(readOnly = true)
	public StudentView get(Long id) {
		return StudentView.of(students.findById(id).orElseThrow(() -> ApiException.notFound("Student")));
	}

	public StudentView create(StudentRequest request) {
		Student student = new Student();
		student.update(request, findAgent(request.agentId(), true));
		students.save(student);
		if (request.status().earnsCommission()) {
			createCommission(student);
		}
		return StudentView.of(student);
	}

	/**
	 * Keeps the commission in step with the student: enrolling creates it, and leaving cancels
	 * it unless it has been paid.
	 */
	public StudentView update(Long id, StudentRequest request) {
		Student student = lock(id);
		Long oldAgentId = student.getAgent() == null ? null : student.getAgent().getId();
		boolean agentChanged = !Objects.equals(oldAgentId, request.agentId());
		boolean feeChanged = student.getFee().compareTo(request.fee()) != 0;
		boolean justEnrolled = !student.getStatus().earnsCommission() && request.status().earnsCommission();
		Optional<Commission> current = commissions.findCurrent(id);

		if (current.isPresent() && (agentChanged || feeChanged)) {
			throw ApiException.conflict("This student already has a commission, so the agent and fee cannot be changed. "
					+ "An unpaid commission must be cancelled first.");
		}
		student.update(request, findAgent(request.agentId(), agentChanged));

		if (!request.status().earnsCommission()) {
			current.filter(c -> !c.isPaid()).ifPresent(Commission::cancel);
		}
		else if (current.isEmpty() && (justEnrolled || agentChanged || feeChanged)) {
			createCommission(student);
		}
		return StudentView.of(student);
	}

	public void delete(Long id) {
		Student student = lock(id);
		if (commissions.existsByStudentId(id)) {
			throw ApiException.conflict("This student has commission records. Set the status to Withdrawn instead.");
		}
		students.delete(student);
	}

	private Student lock(Long id) {
		return students.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Student"));
	}

	private void createCommission(Student student) {
		if (student.getAgent() != null && student.getFee().signum() > 0) {
			commissions.save(new Commission(student, student.getAgent().getCommissionRate(), null, null));
		}
	}

	private Agent findAgent(Long id, boolean newlyAssigned) {
		if (id == null) {
			return null;
		}
		Agent agent = agents.findById(id)
			.orElseThrow(() -> ApiException.badRequest("The selected agent does not exist"));
		if (newlyAssigned && !agent.isActive()) {
			throw ApiException.badRequest("The selected agent is inactive");
		}
		return agent;
	}

}
