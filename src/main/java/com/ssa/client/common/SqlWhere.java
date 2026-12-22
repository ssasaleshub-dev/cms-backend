package com.ssa.client.common;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the where clause of a search from the filters that were given. */
public final class SqlWhere {

	private final List<String> conditions = new ArrayList<>();

	private final Map<String, Object> params = new HashMap<>();

	/** Adds the condition only when the value is given. */
	public SqlWhere and(String condition, String name, Object value) {
		if (value != null && !(value instanceof String text && text.isEmpty())) {
			conditions.add(condition);
			params.put(name, value instanceof Enum<?> e ? e.name() : value);
		}
		return this;
	}

	public SqlWhere and(boolean when, String condition) {
		if (when) {
			conditions.add(condition);
		}
		return this;
	}

	public SqlWhere param(String name, Object value) {
		params.put(name, value);
		return this;
	}

	/** The where clause, with any extra conditions that always apply. */
	public String sql(String... extra) {
		List<String> all = new ArrayList<>(conditions);
		all.addAll(List.of(extra));
		return all.isEmpty() ? "" : " where " + String.join(" and ", all);
	}

	public Map<String, Object> params() {
		return params;
	}

	/** The parameters plus :limit and :offset for one page. */
	public Map<String, Object> pageParams(int page, int size) {
		Map<String, Object> all = new HashMap<>(params);
		all.put("limit", size);
		all.put("offset", (long) page * size);
		return all;
	}

}
