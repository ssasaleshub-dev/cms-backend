package com.ssa.client.common;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public record PageResponse<T>(List<T> items, long total, int page, int pages) {

	public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
		return new PageResponse<>(page.getContent().stream().map(mapper).toList(), page.getTotalElements(),
				page.getNumber(), page.getTotalPages());
	}

	public static <T> PageResponse<T> of(List<T> items, long total, int page, int size) {
		return new PageResponse<>(items, total, page, (int) ((total + size - 1) / size));
	}

	public static int page(int page) {
		return Math.max(page, 0);
	}

	public static int size(int size) {
		return Math.clamp(size, 1, 100);
	}

	/** Newest first, with the page size kept within sensible limits. */
	public static Pageable request(int page, int size) {
		return PageRequest.of(page(page), size(size), Sort.by(Sort.Direction.DESC, "id"));
	}

}
