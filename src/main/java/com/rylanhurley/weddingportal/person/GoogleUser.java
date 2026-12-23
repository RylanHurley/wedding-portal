package com.rylanhurley.weddingportal.person;

import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** Google's answer together with the account it opens. Lives only during the request that signs someone in. */
class GoogleUser extends DefaultOidcUser {

	private final transient PortalUser account;

	GoogleUser(PortalUser account, OidcUser google) {
		super(google.getAuthorities(), google.getIdToken(), google.getUserInfo());
		this.account = account;
	}

	PortalUser account() {
		return account;
	}
}
