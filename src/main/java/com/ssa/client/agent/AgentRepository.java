package com.ssa.client.agent;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AgentRepository extends JpaRepository<Agent, Long> {

	@Query("""
			select a from Agent a
			where :q = '' or locate(:q, lower(concat(a.name, ' ', coalesce(a.company, ''), ' ', coalesce(a.email, ''),
				' ', coalesce(a.phone, '')))) > 0
			""")
	Page<Agent> search(String q, Pageable pageable);

	List<Agent> findByActiveTrueOrderByName();

	long countByActiveTrue();

}
