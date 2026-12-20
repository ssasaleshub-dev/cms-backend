package com.ssa.client.user;

import java.util.List;

import com.ssa.client.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")
class UserController {

	record CreateRequest(@NotBlank @Size(max = 120) String name, @NotBlank @Email @Size(max = 190) String email,
			@NotBlank @Size(min = 10, max = 72) String password, @NotNull Role role) {
	}

	record UpdateRequest(@NotBlank @Size(max = 120) String name, @NotNull Role role, @NotNull Boolean active) {
	}

	record ResetRequest(@NotBlank @Size(min = 10, max = 72) String password) {
	}

	private final AuthService auth;

	private final UserRepository users;

	UserController(AuthService auth, UserRepository users) {
		this.auth = auth;
		this.users = users;
	}

	@GetMapping
	List<UserView> list() {
		return users.findAll(Sort.by("name")).stream().map(UserView::of).toList();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	UserView create(@Valid @RequestBody CreateRequest body) {
		return UserView.of(auth.create(body.name(), body.email(), body.password(), body.role()));
	}

	@PutMapping("/{id}")
	UserView update(@PathVariable Long id, @Valid @RequestBody UpdateRequest body,
			@AuthenticationPrincipal CurrentUser current) {
		// Keeps at least one working administrator
		if (id.equals(current.id()) && (body.role() != Role.ADMIN || !body.active())) {
			throw ApiException.badRequest("You cannot deactivate yourself or remove your own admin role");
		}
		AppUser user = auth.get(id);
		user.update(body.name().strip(), body.role(), body.active());
		return UserView.of(users.save(user));
	}

	@PostMapping("/{id}/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resetPassword(@PathVariable Long id, @Valid @RequestBody ResetRequest body,
			@AuthenticationPrincipal CurrentUser current) {
		if (id.equals(current.id())) {
			throw ApiException.badRequest("Use Change password for your own account");
		}
		auth.resetPassword(id, body.password());
	}

}
