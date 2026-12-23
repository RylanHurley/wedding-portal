package com.rylanhurley.weddingportal.person;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;

/** Who is signed in: the planner (ADMIN) or one of a couple (CLIENT), never both. */
public record PortalUser(UUID personId, boolean isAdmin) {

	public Authentication authentication() {
		return new PreAuthenticatedAuthenticationToken(this, null,
				List.of(new SimpleGrantedAuthority(isAdmin ? "ROLE_ADMIN" : "ROLE_CLIENT")));
	}
}
