package com.ssa.client.student;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface StudentRepository extends JpaRepository<Student, Long> {

	interface StatusCount {

		StudentStatus getStatus();

		long getTotal();

	}

	@EntityGraph(attributePaths = "agent")
	@Query("""
			select s from Student s
			where (:status is null or s.status = :status)
			and (:agentId is null or s.agent.id = :agentId)
			and (:q = '' or locate(:q, lower(concat(s.name, ' ', coalesce(s.email, ''), ' ', coalesce(s.phone, ''), ' ',
				coalesce(s.course, ''), ' ', coalesce(s.institution, '')))) > 0)
			""")
	Page<Student> search(String q, StudentStatus status, Long agentId, Pageable pageable);

	/** Locks the student, so two requests cannot both create a commission. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from Student s where s.id = :id")
	Optional<Student> findForUpdate(Long id);

	@Query("select s.status as status, count(s) as total from Student s group by s.status")
	List<StatusCount> countByStatus();

}
