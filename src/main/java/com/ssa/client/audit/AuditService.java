package com.ssa.client.audit;

import java.sql.Types;

import com.ssa.client.user.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Writes the change history. Call it inside the same transaction as the change it describes. */
@Service
public class AuditService {

	private final JdbcClient jdbc;

	private final JsonMapper json;

	AuditService(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/** A change by the signed-in user. Before and after are saved as JSON. */
	public void record(String action, String entityType, Long entityId, String summary, Object before, Object after) {
		CurrentUser user = currentUser();
		insert(user == null ? null : user.id(), user == null ? null : user.username(), action, entityType, entityId,
				summary, before, after);
	}

	/** An event where nobody is signed in yet, such as a sign-in attempt. */
	public void recordAs(Long userId, String username, String action, String entityType, Long entityId,
			String summary) {
		insert(userId, username, action, entityType, entityId, summary, null, null);
	}

	public static CurrentUser currentUser() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getPrincipal() instanceof CurrentUser user ? user : null;
	}

	public static Long currentUserId() {
		CurrentUser user = currentUser();
		if (user == null) {
			throw new IllegalStateException("Nobody is signed in");
		}
		return user.id();
	}

	private void insert(Long userId, String username, String action, String entityType, Long entityId,
			String summary, Object before, Object after) {
		jdbc.sql("""
				insert into audit_log (user_id, username, action, entity_type, entity_id, summary, before_data, after_data)
				values (:userId, :username, :action, :entityType, :entityId, :summary, :before, :after)
				""")
			.param("userId", userId, Types.BIGINT)
			.param("username", cut(username, 60), Types.VARCHAR)
			.param("action", action)
			.param("entityType", entityType)
			.param("entityId", entityId, Types.BIGINT)
			.param("summary", cut(summary, 300))
			.param("before", before == null ? null : json.writeValueAsString(before), Types.VARCHAR)
			.param("after", after == null ? null : json.writeValueAsString(after), Types.VARCHAR)
			.update();
	}

	private static String cut(String text, int max) {
		return text == null || text.length() <= max ? text : text.substring(0, max);
	}

}
