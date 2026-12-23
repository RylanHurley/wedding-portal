package com.rylanhurley.weddingportal.person;

import java.util.Optional;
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
import org.springframework.transaction.annotation.Transactional;

/** Finds or makes the account for someone whose email is confirmed. The same email is always the same person. */
@Service
@Transactional
public class AccountService implements OAuth2UserService<OidcUserRequest, OidcUser> {

	static final String GOOGLE = "https://accounts.google.com";

	private final OidcUserService provider = new OidcUserService();
	private final JdbcClient jdbc;
	private final PortalProperties portal;

	AccountService(JdbcClient jdbc, PortalProperties portal) {
		this.jdbc = jdbc;
		this.portal = portal;
	}

	@Override
	public OidcUser loadUser(OidcUserRequest request) {
		OidcUser google = provider.loadUser(request);
		return new GoogleUser(withGoogle(google), google);
	}

	/** Only Google is trusted to confirm an email. Some other providers let people put any address on their account. */
	public PortalUser withGoogle(OidcUser user) {
		String email = user.getEmail();
		if (!GOOGLE.equals(user.getIssuer().toString()) || email == null
				|| !Boolean.TRUE.equals(user.getEmailVerified())) {
			throw new OAuth2AuthenticationException(new OAuth2Error("email_not_verified"));
		}
		String name = user.getFullName() == null || user.getFullName().isBlank() ? email : user.getFullName();
		UUID person = byGoogleId(user.getSubject()).orElseGet(() -> linkToGoogle(user.getSubject(), email, name));
		update(person, email, name);
		return new PortalUser(person, isPlanner(email));
	}

	/** Never the planner, even with her address. Her side needs Google. */
	public PortalUser withConfirmedEmail(String email, String name) {
		return new PortalUser(findOrCreate(email, name == null || name.isBlank() ? email : name.trim()), false);
	}

	public boolean exists(String email) {
		return byEmail(email).isPresent();
	}

	public boolean isPlanner(String email) {
		return portal.adminEmail().equalsIgnoreCase(email);
	}

	private Optional<UUID> byGoogleId(String subject) {
		return jdbc.sql("select person_id from identity where issuer = :issuer and subject = :subject")
				.param("issuer", GOOGLE).param("subject", subject).query(UUID.class).optional();
	}

	private Optional<UUID> byEmail(String email) {
		return jdbc.sql("select id from person where lower(email) = lower(:email)")
				.param("email", email).query(UUID.class).optional();
	}

	private UUID linkToGoogle(String subject, String email, String name) {
		UUID person = findOrCreate(email, name);
		jdbc.sql("""
				insert into identity (issuer, subject, person_id) values (:issuer, :subject, :person)
				on conflict do nothing
				""").param("issuer", GOOGLE).param("subject", subject).param("person", person).update();
		return person;
	}

	/** The unique email decides, so two sign-ins at the same moment can't make two accounts. */
	private UUID findOrCreate(String email, String name) {
		jdbc.sql("""
				insert into person (id, email, name) values (:id, :email, :name)
				on conflict (lower(email)) do nothing
				""").param("id", UUID.randomUUID()).param("email", email).param("name", name).update();
		return byEmail(email).orElseThrow();
	}

	/** Follows changes made at Google, unless the new address already belongs to someone else here. */
	private void update(UUID person, String email, String name) {
		jdbc.sql("""
				update person set name = :name, email = case when exists (
					select 1 from person other where lower(other.email) = lower(:email) and other.id <> :id)
					then email else :email end
				where id = :id
				""").param("name", name).param("email", email).param("id", person).update();
	}
}
