package com.ssa.client.audit;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.ssa.client.common.PageResponse;
import com.ssa.client.common.SqlWhere;
import com.ssa.client.common.Text;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read only. Nothing in the app can change or delete the history. */
@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasRole('ADMIN')")
class AuditController {

	record AuditView(Long id, OffsetDateTime createdAt, String username, String action, String entityType, Long entityId,
			String summary, String beforeData, String afterData) {
	}

	private final JdbcClient jdbc;

	AuditController(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@GetMapping
	PageResponse<AuditView> list(@RequestParam(required = false) String entityType,
			@RequestParam(required = false) Long entityId, @RequestParam(defaultValue = "") String q,
			@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
		int p = PageResponse.page(page);
		int s = PageResponse.size(size);
		SqlWhere where = new SqlWhere().and("entity_type = :entityType", "entityType", Text.clean(entityType))
			.and("entity_id = :entityId", "entityId", entityId)
			.and("position(:q in lower(coalesce(username, '') || ' ' || summary)) > 0", "q", Text.lower(q))
			.and("(created_at at time zone 'Asia/Kolkata')::date >= :from", "from", from)
			.and("(created_at at time zone 'Asia/Kolkata')::date <= :to", "to", to);
		long total = jdbc.sql("select count(*) from audit_log" + where.sql())
			.params(where.params())
			.query(Long.class)
			.single();
		var items = jdbc
			.sql("select id, created_at, username, action, entity_type, entity_id, summary, before_data, after_data from audit_log"
					+ where.sql() + " order by id desc limit :limit offset :offset")
			.params(where.pageParams(p, s))
			.query(AuditView.class)
			.list();
		return PageResponse.of(items, total, p, s);
	}

}
