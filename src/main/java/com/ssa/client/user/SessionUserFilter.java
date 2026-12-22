package com.ssa.client.user;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Loads the user from the database on every request, so deactivating someone or changing
 * their role or password takes effect immediately.
 */
class SessionUserFilter extends OncePerRequestFilter {

	private static final String USER_ID = "userId";

	private static final String VERSION = "sessionVersion";

	/** All that a user who must choose a new password can do until they have. */
	private static final Set<String> BEFORE_PASSWORD_CHANGE = Set.of("/api/auth/status", "/api/auth/password",
			"/api/auth/logout", "/api/health");

	private final UserRepository users;

	SessionUserFilter(UserRepository users) {
		this.users = users;
	}

	/** Always starts a new session, so a session ID known before sign-in is useless. */
	static void signIn(HttpServletRequest request, AppUser user) {
		HttpSession old = request.getSession(false);
		if (old != null) {
			old.invalidate();
		}
		HttpSession session = request.getSession(true);
		session.setAttribute(USER_ID, user.getId());
		session.setAttribute(VERSION, user.getSessionVersion());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session != null && session.getAttribute(USER_ID) instanceof Long id) {
			Object version = session.getAttribute(VERSION);
			Optional<AppUser> user = users.findById(id)
				.filter(u -> u.isActive() && Integer.valueOf(u.getSessionVersion()).equals(version));
			if (user.isPresent()) {
				authenticate(user.get());
				if (user.get().isMustChangePassword() && !BEFORE_PASSWORD_CHANGE.contains(request.getRequestURI())) {
					response.setStatus(HttpStatus.FORBIDDEN.value());
					response.setContentType("application/problem+json");
					response.getWriter()
						.write("{\"status\":403,\"code\":\"PASSWORD_CHANGE_REQUIRED\","
								+ "\"detail\":\"Choose a new password before continuing\"}");
					return;
				}
			}
		}
		chain.doFilter(request, response);
	}

	private void authenticate(AppUser user) {
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		CurrentUser current = new CurrentUser(user.getId(), user.getUsername(), user.getRole(),
				user.isMustChangePassword());
		context.setAuthentication(new UsernamePasswordAuthenticationToken(current, null,
				List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
		SecurityContextHolder.setContext(context);
	}

}
