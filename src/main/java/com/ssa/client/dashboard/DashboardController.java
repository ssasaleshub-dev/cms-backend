package com.ssa.client.dashboard;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.ssa.client.agent.AgentRepository;
import com.ssa.client.commission.CommissionService;
import com.ssa.client.student.StudentRepository;
import com.ssa.client.student.StudentRepository.StatusCount;
import com.ssa.client.student.StudentService;
import com.ssa.client.student.StudentStatus;
import com.ssa.client.student.StudentView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DashboardController {

	record Dashboard(Map<StudentStatus, Long> students, long activeAgents,
			List<CommissionService.StatusTotal> commissions, List<StudentView> recentStudents) {
	}

	private final StudentRepository students;

	private final StudentService studentService;

	private final AgentRepository agents;

	private final CommissionService commissions;

	DashboardController(StudentRepository students, StudentService studentService, AgentRepository agents,
			CommissionService commissions) {
		this.students = students;
		this.studentService = studentService;
		this.agents = agents;
		this.commissions = commissions;
	}

	@GetMapping("/api/dashboard")
	Dashboard dashboard() {
		Map<StudentStatus, Long> counts = students.countByStatus()
			.stream()
			.collect(Collectors.toMap(StatusCount::getStatus, StatusCount::getTotal));
		return new Dashboard(counts, agents.countByActiveTrue(), commissions.totals(null),
				studentService.search("", null, null, 0, 5).items());
	}

}
