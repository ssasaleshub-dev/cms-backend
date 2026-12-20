package com.ssa.client.student;

import java.math.BigDecimal;
import java.time.Instant;

import com.ssa.client.agent.Agent;

public record StudentView(Long id, String name, String email, String phone, String country, String institution,
		String course, String intake, BigDecimal fee, StudentStatus status, Long agentId, String agentName,
		String notes, Instant createdAt) {

	static StudentView of(Student s) {
		Agent agent = s.getAgent();
		return new StudentView(s.getId(), s.getName(), s.getEmail(), s.getPhone(), s.getCountry(), s.getInstitution(),
				s.getCourse(), s.getIntake(), s.getFee(), s.getStatus(), agent == null ? null : agent.getId(),
				agent == null ? null : agent.getName(), s.getNotes(), s.getCreatedAt());
	}

}
