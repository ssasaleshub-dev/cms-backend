package com.ssa.client.commission;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;

import com.ssa.client.agent.Agent;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.Text;
import com.ssa.client.student.Student;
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

/** What we owe an agent for one student. Goes from pending to approved to paid. */
@Entity
public class Commission {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	private Student student;

	@ManyToOne(fetch = FetchType.LAZY)
	private Agent agent;

	private BigDecimal baseAmount;

	private BigDecimal rate;

	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	private CommissionStatus status = CommissionStatus.PENDING;

	private LocalDate dueDate;

	private LocalDate paidDate;

	private String paymentReference;

	private String notes;

	private Instant createdAt = Instant.now();

	protected Commission() {
	}

	public Commission(Student student, BigDecimal rate, LocalDate dueDate, String notes) {
		this.student = student;
		this.agent = student.getAgent();
		this.baseAmount = student.getFee();
		setTerms(rate, dueDate, notes);
	}

	private void setTerms(BigDecimal rate, LocalDate dueDate, String notes) {
		this.rate = rate;
		this.amount = baseAmount.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
		this.dueDate = dueDate;
		this.notes = Text.clean(notes);
	}

	void edit(BigDecimal rate, LocalDate dueDate, String notes) {
		require(status == CommissionStatus.PENDING, "Only pending commissions can be edited");
		setTerms(rate, dueDate, notes);
	}

	void approve() {
		require(status == CommissionStatus.PENDING, "Only pending commissions can be approved");
		status = CommissionStatus.APPROVED;
	}

	void pay(LocalDate date, String reference) {
		require(status == CommissionStatus.APPROVED, "Only approved commissions can be marked as paid");
		status = CommissionStatus.PAID;
		paidDate = date;
		paymentReference = Text.clean(reference);
	}

	public void cancel() {
		require(status == CommissionStatus.PENDING || status == CommissionStatus.APPROVED,
				"Only unpaid commissions can be cancelled");
		status = CommissionStatus.CANCELLED;
	}

	private static void require(boolean allowed, String message) {
		if (!allowed) {
			throw ApiException.conflict(message);
		}
	}

	public boolean isPaid() {
		return status == CommissionStatus.PAID;
	}

	public Long getId() {
		return id;
	}

	public Student getStudent() {
		return student;
	}

	public Agent getAgent() {
		return agent;
	}

	public BigDecimal getBaseAmount() {
		return baseAmount;
	}

	public BigDecimal getRate() {
		return rate;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public CommissionStatus getStatus() {
		return status;
	}

	public LocalDate getDueDate() {
		return dueDate;
	}

	public LocalDate getPaidDate() {
		return paidDate;
	}

	public String getPaymentReference() {
		return paymentReference;
	}

	public String getNotes() {
		return notes;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
