package com.rylanhurley.weddingportal.person;

import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

/** Runs after the provider has confirmed who someone is: saves the account and decides if it is the planner. */
@Service
public class PortalUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

	static final String GOOGLE = "https://accounts.google.com";

	private final OidcUserService provider = new OidcUserService();
	private final JdbcClient jdbc;
	private final PortalProperties portal;

	public PortalUserService(JdbcClient jdbc, PortalProperties portal) {
		this.jdbc = jdbc;
		this.portal = portal;
	}

	@Override
	public OidcUser loadUser(OidcUserRequest request) {
		return signIn(provider.loadUser(request));
	}

	public PortalUser signIn(OidcUser user) {
		String email = user.getEmail();
		if (email == null || !Boolean.TRUE.equals(user.getEmailVerified())) {
			throw new OAuth2AuthenticationException(new OAuth2Error("email_not_verified"));
		}
		String issuer = user.getIssuer().toString();
		UUID personId = save(issuer, user.getSubject(), email, user.getFullName());
		return new PortalUser(personId, isAdmin(issuer, email), user.getIdToken(), user.getUserInfo());
	}

	/** Google only: some other providers let people put any email address on their account. */
	private boolean isAdmin(String issuer, String email) {
		return GOOGLE.equals(issuer) && portal.adminEmail().equalsIgnoreCase(email);
	}

	/** One statement, so two sign-ins at the same moment cannot create two accounts. */
	private UUID save(String issuer, String subject, String email, String name) {
		return jdbc.sql("""
				insert into person (id, issuer, subject, email, name)
				values (:id, :issuer, :subject, :email, :name)
				on conflict (issuer, subject) do update set email = excluded.email, name = excluded.name
				returning id
				""")
				.param("id", UUID.randomUUID())
				.param("issuer", issuer)
				.param("subject", subject)
				.param("email", email)
				.param("name", name == null || name.isBlank() ? email : name)
				.query(UUID.class)
				.single();
	}
}
