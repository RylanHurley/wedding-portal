package com.rylanhurley.weddingportal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.rylanhurley.weddingportal.person.AccountService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Runs the whole app against a real PostgreSQL, with people who signed in through the real sign-in code. */
@SpringBootTest
@TestPropertySource(properties = {
		"spring.security.oauth2.client.registration.google.client-id=test",
		"spring.security.oauth2.client.registration.google.client-secret=test",
		"portal.admin-email=" + PortalTest.PLANNER_EMAIL,
		"portal.email.api-key=test-key", "portal.email.from=Portal <codes@example.com>" })
@AutoConfigureMockMvc
abstract class PortalTest {

	static final String PLANNER_EMAIL = "planner@example.com";
	static final String GOOGLE = "https://accounts.google.com";
	static final FakeInternet INTERNET = new FakeInternet();
	private static final EmbeddedPostgres DATABASE = startDatabase();

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	AccountService accounts;
	@Autowired
	PlannerService planner;

	private static EmbeddedPostgres startDatabase() {
		try {
			return EmbeddedPostgres.start();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@DynamicPropertySource
	static void database(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", () -> DATABASE.getJdbcUrl("postgres", "postgres"));
		registry.add("spring.datasource.username", () -> "postgres");
		registry.add("spring.datasource.password", () -> "postgres");
		registry.add("portal.email.api", () -> INTERNET.address("/emails"));
		String google = "spring.security.oauth2.client.provider.google.";
		registry.add(google + "token-uri", () -> INTERNET.address("/token"));
		registry.add(google + "jwk-set-uri", () -> INTERNET.address("/keys"));
		registry.add(google + "user-info-uri", () -> INTERNET.address("/userinfo"));
	}

	@BeforeEach
	void emptyDatabase() {
		jdbc.sql("truncate person, wedding, email_code, attempt cascade").update();
		INTERNET.reset();
	}

	static OidcUser providerUser(String issuer, String subject, String email, Boolean verified, String name) {
		Map<String, Object> claims = new HashMap<>(Map.of("iss", issuer, "sub", subject));
		claims.put("email", email);
		claims.put("email_verified", verified);
		claims.put("name", name);
		Instant now = Instant.now();
		return new DefaultOidcUser(List.of(new SimpleGrantedAuthority("OIDC_USER")),
				new OidcIdToken("token", now, now.plusSeconds(60), claims));
	}

	PortalUser signIn(String name) {
		String email = name.toLowerCase() + "@example.com";
		return accounts.withGoogle(providerUser(GOOGLE, "google-" + name, email, true, name));
	}

	static RequestPostProcessor as(PortalUser user) {
		return authentication(user.authentication());
	}

	/** Without its checklist, so a test only sees the to-dos it adds. */
	UUID wedding(String name) {
		UUID id = planner.create(name, null).getId();
		jdbc.sql("delete from task where wedding_id = :id").param("id", id).update();
		return id;
	}

	void join(PortalUser user, UUID weddingId) throws Exception {
		mvc.perform(post("/join").with(as(user)).with(csrf()).param("code", planner.wedding(weddingId).getJoinCode()));
	}

	UUID membershipOf(PortalUser user, UUID weddingId) {
		return jdbc.sql("select id from membership where person_id = ? and wedding_id = ?")
				.param(user.personId()).param(weddingId).query(UUID.class).single();
	}

	PortalUser member(String name, UUID weddingId) throws Exception {
		PortalUser user = signIn(name);
		join(user, weddingId);
		return user;
	}

	long count(String table) {
		return jdbc.sql("select count(*) from " + table).query(Long.class).single();
	}

	static Resource bytes(byte[] content) {
		return new ByteArrayResource(content);
	}
}
