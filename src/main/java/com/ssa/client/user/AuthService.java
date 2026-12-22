package com.ssa.client.user;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

import com.ssa.client.common.ApiException;
import com.ssa.client.common.Text;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AuthService {

	private static final int MAX_FAILED_LOGINS = 5;

	private static final Duration LOCK_TIME = Duration.ofMinutes(15);

	private final UserRepository users;

	private final PasswordEncoder encoder;

	private final String unknownUserHash;

	AuthService(UserRepository users, PasswordEncoder encoder) {
		this.users = users;
		this.encoder = encoder;
		this.unknownUserHash = encoder.encode("unknown-user");
	}

	/** Empty when the details are wrong, rather than an exception, so the failed attempt is saved. */
	@Transactional
	public Optional<AppUser> login(String username, String password) {
		Optional<AppUser> found = users.findByUsername(Text.lower(username));
		// Always check a hash, so response time does not reveal which usernames exist
		boolean matches = encoder.matches(password, found.map(AppUser::getPasswordHash).orElse(unknownUserHash));
		if (found.isEmpty() || found.get().isLocked()) {
			return Optional.empty();
		}
		AppUser user = found.get();
		if (!matches) {
			user.loginFailed(MAX_FAILED_LOGINS, LOCK_TIME);
			return Optional.empty();
		}
		user.loginSucceeded();
		return user.isActive() ? found : Optional.empty();
	}

	public boolean needsSetup() {
		return users.count() == 0;
	}

	/** Creates the first administrator. Only possible while there are no users. */
	public synchronized AppUser setup(String username, String password) {
		if (!needsSetup()) {
			throw ApiException.conflict("Setup has already been completed");
		}
		return create(username, password, Role.ADMIN);
	}

	public AppUser create(String username, String password, Role role) {
		String normalized = Text.lower(username);
		if (users.existsByUsername(normalized)) {
			throw ApiException.conflict("This username is already taken");
		}
		return users.save(new AppUser(normalized, hash(password), role));
	}

	@Transactional
	public AppUser changeOwnPassword(Long userId, String current, String next) {
		AppUser user = get(userId);
		if (!encoder.matches(current, user.getPasswordHash())) {
			throw ApiException.badRequest("Your current password is incorrect");
		}
		user.changePassword(hash(next));
		return user;
	}

	@Transactional
	public void resetPassword(Long userId, String password) {
		get(userId).changePassword(hash(password));
	}

	public AppUser get(Long id) {
		return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
	}

	private String hash(String password) {
		// BCrypt cannot use more than 72 bytes
		if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
			throw ApiException.badRequest("Password is too long");
		}
		return encoder.encode(password);
	}

}
