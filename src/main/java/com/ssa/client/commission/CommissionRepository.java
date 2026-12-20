package com.ssa.client.commission;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface CommissionRepository extends JpaRepository<Commission, Long> {

	interface StatusSum {

		CommissionStatus getStatus();

		long getTotal();

		BigDecimal getAmount();

	}

	@EntityGraph(attributePaths = { "student", "agent" })
	@Query("""
			select c from Commission c
			where (:status is null or c.status = :status)
			and (:agentId is null or c.agent.id = :agentId)
			and (:q = '' or locate(:q, lower(concat(c.student.name, ' ', c.agent.name, ' ',
				coalesce(c.paymentReference, '')))) > 0)
			""")
	Page<Commission> search(String q, CommissionStatus status, Long agentId, Pageable pageable);

	/** The student's one commission that has not been cancelled. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select c from Commission c where c.student.id = :studentId
			and c.status <> com.ssa.client.commission.CommissionStatus.CANCELLED
			""")
	Optional<Commission> findCurrent(Long studentId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from Commission c where c.id = :id")
	Optional<Commission> findForUpdate(Long id);

	boolean existsByStudentId(Long studentId);

	@Query("""
			select c.status as status, count(c) as total, sum(c.amount) as amount from Commission c
			where (:agentId is null or c.agent.id = :agentId) group by c.status
			""")
	List<StatusSum> totals(Long agentId);

}
