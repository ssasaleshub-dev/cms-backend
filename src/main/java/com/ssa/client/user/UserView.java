package com.ssa.client.user;

record UserView(Long id, String username, Role role, boolean active, boolean mustChangePassword) {

	static UserView of(AppUser u) {
		return new UserView(u.getId(), u.getUsername(), u.getRole(), u.isActive(), u.isMustChangePassword());
	}

}
