package com.ssa.client.user;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

import com.ssa.client.audit.AuditService;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.Text;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AuthService {

	static final int MIN_PASSWORD = 10;

	private static final int MAX_FAILED_LOGINS = 5;

	private static final Duration LOCK_TIME = Duration.ofMinutes(15);

	private final UserRepository users;

	private final PasswordEncoder encoder;

	private final AuditService audit;

	private final String unknownUserHash;

	AuthService(UserRepository users, PasswordEncoder encoder, AuditService audit) {
		this.users = users;
		this.encoder = encoder;
		this.audit = audit;
		this.unknownUserHash = encoder.encode("unknown-user");
	}

	/** Empty when the details are wrong, rather than an exception, so the failed attempt is saved. */
	@Transactional
	public Optional<AppUser> login(String username, String password) {
		String name = Text.lower(username);
		Optional<AppUser> found = users.findByUsername(name);
		// Always check a hash, so response time does not reveal which usernames exist
		boolean matches = encoder.matches(password, found.map(AppUser::getPasswordHash).orElse(unknownUserHash));
		if (found.isEmpty()) {
			audit.recordAs(null, name, "LOGIN_FAILED", "USER", null, "Sign-in failed: unknown username");
			return Optional.empty();
		}
		AppUser user = found.get();
		if (user.isLocked()) {
			failed(user, "Sign-in refused: blocked after too many wrong passwords");
			return Optional.empty();
		}
		if (!matches) {
			user.loginFailed(MAX_FAILED_LOGINS, LOCK_TIME);
			failed(user, user.isLocked() ? "Wrong password. Sign-in blocked for 15 minutes." : "Wrong password");
			return Optional.empty();
		}
		user.loginSucceeded();
		if (!user.isActive()) {
			failed(user, "Sign-in refused: user is inactive");
			return Optional.empty();
		}
		// Passwords set before the 10 character rule must be replaced
		if (password.length() < MIN_PASSWORD) {
			user.requirePasswordChange();
		}
		audit.recordAs(user.getId(), user.getUsername(), "LOGIN", "USER", user.getId(), "Signed in");
		return found;
	}

	private void failed(AppUser user, String summary) {
		audit.recordAs(user.getId(), user.getUsername(), "LOGIN_FAILED", "USER", user.getId(), summary);
	}

	public void logout(CurrentUser current) {
		audit.recordAs(current.id(), current.username(), "LOGOUT", "USER", current.id(), "Signed out");
	}

	public boolean needsSetup() {
		return users.count() == 0;
	}

	/** Creates the first administrator. Only possible while there are no users. */
	@Transactional
	public synchronized AppUser setup(String username, String password) {
		if (!needsSetup()) {
			throw ApiException.conflict("Setup has already been completed");
		}
		AppUser user = save(username, password, Role.ADMIN, false);
		audit.recordAs(user.getId(), user.getUsername(), "CREATE", "USER", user.getId(),
				"Set up SSA-CMS with administrator " + user.getUsername());
		return user;
	}

	/** A user added by an administrator chooses their own password at first sign-in. */
	@Transactional
	public AppUser create(String username, String password, Role role) {
		AppUser user = save(username, password, role, true);
		audit.record("CREATE", "USER", user.getId(), "Added user " + user.getUsername() + " (" + role + ")", null,
				UserView.of(user));
		return user;
	}

	@Transactional
	public AppUser update(Long id, Role role, boolean active) {
		AppUser user = get(id);
		UserView before = UserView.of(user);
		user.update(role, active);
		audit.record("UPDATE", "USER", id,
				"Changed user " + user.getUsername() + " to " + role + (active ? "" : ", inactive"), before,
				UserView.of(user));
		return user;
	}

	@Transactional
	public AppUser changeOwnPassword(Long userId, String current, String next) {
		AppUser user = get(userId);
		if (!encoder.matches(current, user.getPasswordHash())) {
			throw ApiException.badRequest("Your current password is incorrect");
		}
		if (encoder.matches(next, user.getPasswordHash())) {
			throw ApiException.badRequest("Choose a password that is different from the current one");
		}
		user.changePassword(hash(next), false);
		audit.record("PASSWORD", "USER", userId, user.getUsername() + " changed their password", null, null);
		return user;
	}

	/** The user is signed out and must choose a new password at the next sign-in. */
	@Transactional
	public void resetPassword(Long userId, String password) {
		AppUser user = get(userId);
		user.changePassword(hash(password), true);
		audit.record("PASSWORD", "USER", userId, "Reset the password of " + user.getUsername(), null, null);
	}

	public AppUser get(Long id) {
		return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
	}

	private AppUser save(String username, String password, Role role, boolean mustChangePassword) {
		String normalized = Text.lower(username);
		if (users.existsByUsername(normalized)) {
			throw ApiException.conflict("This username is already taken");
		}
		return users.save(new AppUser(normalized, hash(password), role, mustChangePassword));
	}

	private String hash(String password) {
		// BCrypt cannot use more than 72 bytes
		if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
			throw ApiException.badRequest("Password is too long");
		}
		return encoder.encode(password);
	}

}
