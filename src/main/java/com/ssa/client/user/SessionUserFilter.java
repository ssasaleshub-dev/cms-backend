package com.ssa.client.user;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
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
			users.findById(id)
				.filter(u -> u.isActive() && Integer.valueOf(u.getSessionVersion()).equals(version))
				.ifPresent(this::authenticate);
		}
		chain.doFilter(request, response);
	}

	private void authenticate(AppUser user) {
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(new UsernamePasswordAuthenticationToken(new CurrentUser(user.getId(), user.getRole()),
				null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
		SecurityContextHolder.setContext(context);
	}

}
