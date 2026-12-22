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

	private Instant createdAt = Instant.now();

	protected AppUser() {
	}

	AppUser(String username, String passwordHash, Role role) {
		this.username = username;
		this.passwordHash = passwordHash;
		this.role = role;
	}

	void update(Role role, boolean active) {
		this.role = role;
		this.active = active;
	}

	/** Also signs the user out everywhere, because sessions remember the version. */
	void changePassword(String passwordHash) {
		this.passwordHash = passwordHash;
		this.sessionVersion++;
		loginSucceeded();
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

}
