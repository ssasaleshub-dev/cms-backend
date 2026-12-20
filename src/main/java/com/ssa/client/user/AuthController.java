package com.ssa.client.user;

import com.ssa.client.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {

	record Status(boolean needsSetup, UserView user) {
	}

	record LoginRequest(@NotBlank String email, @NotBlank @Size(max = 200) String password) {
	}

	record SetupRequest(@NotBlank @Size(max = 120) String name, @NotBlank @Email @Size(max = 190) String email,
			@NotBlank @Size(min = 10, max = 72) String password) {
	}

	record PasswordRequest(@NotBlank @Size(max = 200) String currentPassword,
			@NotBlank @Size(min = 10, max = 72) String newPassword) {
	}

	private final AuthService auth;

	AuthController(AuthService auth) {
		this.auth = auth;
	}

	@GetMapping("/status")
	Status status(@AuthenticationPrincipal CurrentUser current) {
		return current == null ? new Status(auth.needsSetup(), null)
				: new Status(false, UserView.of(auth.get(current.id())));
	}

	@PostMapping("/login")
	UserView login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
		AppUser user = auth.login(body.email(), body.password())
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
					"Incorrect email or password. After 5 failed attempts, sign-in is blocked for 15 minutes."));
		SessionUserFilter.signIn(request, user);
		return UserView.of(user);
	}

	@PostMapping("/setup")
	UserView setup(@Valid @RequestBody SetupRequest body, HttpServletRequest request) {
		AppUser user = auth.setup(body.name(), body.email(), body.password());
		SessionUserFilter.signIn(request, user);
		return UserView.of(user);
	}

	@PostMapping("/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changePassword(@Valid @RequestBody PasswordRequest body, @AuthenticationPrincipal CurrentUser current,
			HttpServletRequest request) {
		// Signs out other devices and keeps this one signed in
		SessionUserFilter.signIn(request,
				auth.changeOwnPassword(current.id(), body.currentPassword(), body.newPassword()));
	}

	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void logout(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
	}

}
