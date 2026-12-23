package com.rylanhurley.weddingportal.person;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

/** Who is signed in: the planner (ADMIN) or a client (CLIENT), never both. */
public class PortalUser extends DefaultOidcUser {

	private final UUID personId;
	private final boolean admin;

	public PortalUser(UUID personId, boolean admin, OidcIdToken idToken, OidcUserInfo userInfo) {
		super(List.of(new SimpleGrantedAuthority(admin ? "ROLE_ADMIN" : "ROLE_CLIENT")), idToken, userInfo);
		this.personId = personId;
		this.admin = admin;
	}

	public UUID personId() {
		return personId;
	}

	public boolean isAdmin() {
		return admin;
	}
}
