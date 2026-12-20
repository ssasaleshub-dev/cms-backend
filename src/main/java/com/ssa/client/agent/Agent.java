package com.ssa.client.agent;

import java.math.BigDecimal;
import java.time.Instant;

import com.ssa.client.common.Text;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Agent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	private String company;

	private String email;

	private String phone;

	private String address;

	private BigDecimal commissionRate;

	private boolean active;

	private String notes;

	private Instant createdAt = Instant.now();

	void update(AgentRequest r) {
		name = r.name().strip();
		company = Text.clean(r.company());
		email = Text.clean(r.email());
		phone = Text.clean(r.phone());
		address = Text.clean(r.address());
		commissionRate = r.commissionRate();
		active = r.active();
		notes = Text.clean(r.notes());
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getCompany() {
		return company;
	}

	public String getEmail() {
		return email;
	}

	public String getPhone() {
		return phone;
	}

	public String getAddress() {
		return address;
	}

	public BigDecimal getCommissionRate() {
		return commissionRate;
	}

	public boolean isActive() {
		return active;
	}

	public String getNotes() {
		return notes;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
