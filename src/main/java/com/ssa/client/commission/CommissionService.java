package com.ssa.client.commission;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;

import com.ssa.client.common.ApiException;
import com.ssa.client.common.PageResponse;
import com.ssa.client.common.Text;
import com.ssa.client.student.Student;
import com.ssa.client.student.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CommissionService {

	public record CommissionView(Long id, Long studentId, String studentName, Long agentId, String agentName,
			BigDecimal baseAmount, BigDecimal rate, BigDecimal amount, CommissionStatus status, LocalDate dueDate,
			LocalDate paidDate, String paymentReference, String notes, Instant createdAt) {

		static CommissionView of(Commission c) {
			return new CommissionView(c.getId(), c.getStudent().getId(), c.getStudent().getName(), c.getAgent().getId(),
					c.getAgent().getName(), c.getBaseAmount(), c.getRate(), c.getAmount(), c.getStatus(),
					c.getDueDate(), c.getPaidDate(), c.getPaymentReference(), c.getNotes(), c.getCreatedAt());
		}

	}

	public record StatusTotal(CommissionStatus status, long count, BigDecimal amount) {
	}

	private final CommissionRepository commissions;

	private final StudentRepository students;

	CommissionService(CommissionRepository commissions, StudentRepository students) {
		this.commissions = commissions;
		this.students = students;
	}

	@Transactional(readOnly = true)
	public PageResponse<CommissionView> search(String q, CommissionStatus status, Long agentId, int page, int size) {
		return PageResponse.of(commissions.search(Text.lower(q), status, agentId, PageResponse.request(page, size)),
				CommissionView::of);
	}

	@Transactional(readOnly = true)
	public List<StatusTotal> totals(Long agentId) {
		return commissions.totals(agentId)
			.stream()
			.map(t -> new StatusTotal(t.getStatus(), t.getTotal(), t.getAmount()))
			.toList();
	}

	/** For when the automatic commission was cancelled and a new one is needed. */
	public CommissionView create(Long studentId, BigDecimal rate, LocalDate dueDate, String notes) {
		Student student = students.findForUpdate(studentId).orElseThrow(() -> ApiException.notFound("Student"));
		if (!student.getStatus().earnsCommission()) {
			throw ApiException.conflict("The student must be enrolled first");
		}
		if (student.getAgent() == null || student.getFee().signum() == 0) {
			throw ApiException.conflict("The student needs an agent and a fee first");
		}
		if (commissions.findCurrent(studentId).isPresent()) {
			throw ApiException.conflict("This student already has a commission");
		}
		BigDecimal finalRate = rate == null ? student.getAgent().getCommissionRate() : rate;
		return CommissionView.of(commissions.save(new Commission(student, finalRate, dueDate, notes)));
	}

	/** Runs one of the state changes defined on Commission. */
	public CommissionView change(Long id, Consumer<Commission> change) {
		Commission commission = commissions.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Commission"));
		change.accept(commission);
		return CommissionView.of(commission);
	}

}
