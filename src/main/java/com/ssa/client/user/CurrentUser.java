package com.ssa.client.user;

/** The signed-in user, available in controllers through @AuthenticationPrincipal. */
public record CurrentUser(Long id, Role role) {
}
