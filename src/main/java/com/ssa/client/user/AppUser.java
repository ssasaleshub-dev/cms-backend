package com.ssa.client.user;

import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class AppUser {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String username;

	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	private Role role;

	private boolean active = true;

	private int sessionVersion;

	private int failedLogins;

	private Instant lockedUntil;

	private boolean mustChangePassword;

	private Instant createdAt = Instant.now();

	protected AppUser() {
	}

	AppUser(String username, String passwordHash, Role role, boolean mustChangePassword) {
		this.username = username;
		this.passwordHash = passwordHash;
		this.role = role;
		this.mustChangePassword = mustChangePassword;
	}

	void update(Role role, boolean active) {
		this.role = role;
		this.active = active;
	}

	/** Also signs the user out everywhere, because sessions remember the version. */
	void changePassword(String passwordHash, boolean mustChangePassword) {
		this.passwordHash = passwordHash;
		this.mustChangePassword = mustChangePassword;
		this.sessionVersion++;
		loginSucceeded();
	}

	void requirePasswordChange() {
		mustChangePassword = true;
	}

	boolean isLocked() {
		return lockedUntil != null && lockedUntil.isAfter(Instant.now());
	}

	void loginSucceeded() {
		failedLogins = 0;
		lockedUntil = null;
	}

	void loginFailed(int limit, Duration lockFor) {
		if (++failedLogins >= limit) {
			failedLogins = 0;
			lockedUntil = Instant.now().plus(lockFor);
		}
	}

	public Long getId() {
		return id;
	}

	public String getUsername() {
		return username;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public Role getRole() {
		return role;
	}

	public boolean isActive() {
		return active;
	}

	public int getSessionVersion() {
		return sessionVersion;
	}

	public boolean isMustChangePassword() {
		return mustChangePassword;
	}

}
