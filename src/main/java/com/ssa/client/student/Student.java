package com.ssa.client.student;

import java.math.BigDecimal;
import java.time.Instant;

import com.ssa.client.agent.Agent;
import com.ssa.client.common.Text;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Student {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	private String email;

	private String phone;

	private String country;

	private String institution;

	private String course;

	private String intake;

	private BigDecimal fee;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	private StudentStatus status;

	@ManyToOne(fetch = FetchType.LAZY)
	private Agent agent;

	private String notes;

	private Instant createdAt = Instant.now();

	void update(StudentRequest r, Agent agent) {
		name = r.name().strip();
		email = Text.clean(r.email());
		phone = Text.clean(r.phone());
		country = Text.clean(r.country());
		institution = Text.clean(r.institution());
		course = Text.clean(r.course());
		intake = Text.clean(r.intake());
		fee = r.fee();
		status = r.status();
		this.agent = agent;
		notes = Text.clean(r.notes());
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getEmail() {
		return email;
	}

	public String getPhone() {
		return phone;
	}

	public String getCountry() {
		return country;
	}

	public String getInstitution() {
		return institution;
	}

	public String getCourse() {
		return course;
	}

	public String getIntake() {
		return intake;
	}

	public BigDecimal getFee() {
		return fee;
	}

	public StudentStatus getStatus() {
		return status;
	}

	public Agent getAgent() {
		return agent;
	}

	public String getNotes() {
		return notes;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
