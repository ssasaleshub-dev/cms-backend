package com.ssa.client.user;

record UserView(Long id, String name, String email, Role role, boolean active) {

	static UserView of(AppUser u) {
		return new UserView(u.getId(), u.getName(), u.getEmail(), u.getRole(), u.isActive());
	}

}
