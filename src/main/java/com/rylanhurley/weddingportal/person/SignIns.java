package com.rylanhurley.weddingportal.person;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * Keeps people signed in. The browser holds a random cookie and the database knows who it belongs to, so a restart
 * or a new version signs nobody out, and deleting the row signs that device out at once.
 */
@Component
public class SignIns implements SecurityContextRepository {

	/** The longest a browser will keep a cookie. */
	public static final Duration LIFE = Duration.ofDays(400);

	private final JdbcClient jdbc;
	private final PortalProperties portal;
	private final boolean secure;
	private final String cookieName;

	SignIns(JdbcClient jdbc, PortalProperties portal,
			@Value("${server.servlet.session.cookie.secure}") boolean secure) {
		this.jdbc = jdbc;
		this.portal = portal;
		this.secure = secure;
		this.cookieName = cookieName("signin", secure);
	}

	/** Browsers only accept a __Host- cookie over https and from this exact site. */
	public static String cookieName(String name, boolean secure) {
		return secure ? "__Host-" + name : name;
	}

	/** Google's email is null for someone who signed in with an emailed code. */
	public void start(UUID personId, String googleEmail, HttpServletRequest request, HttpServletResponse response) {
		end(request);
		jdbc.sql("delete from sign_in where created_at < now() - make_interval(days => :days)")
				.param("days", (int) LIFE.toDays()).update();
		String token = Secrets.token();
		jdbc.sql("insert into sign_in (token_hash, person_id, google_email) values (:hash, :person, :google)")
				.param("hash", Secrets.hash(token)).param("person", personId).param("google", googleEmail).update();
		setCookie(response, token, LIFE);
	}

	public void endEverywhere(UUID personId) {
		jdbc.sql("delete from sign_in where person_id = :person").param("person", personId).update();
	}

	@Override
	public SecurityContext loadContext(HttpRequestResponseHolder exchange) {
		SecurityContext context = new SecurityContextImpl();
		token(exchange.getRequest()).flatMap(this::owner).map(PortalUser::authentication)
				.ifPresent(context::setAuthentication);
		return context;
	}

	/** Spring calls this when Google has signed someone in, and with an empty context when they sign out. */
	@Override
	public void saveContext(SecurityContext context, HttpServletRequest request, HttpServletResponse response) {
		Authentication authentication = context.getAuthentication();
		if (authentication == null) {
			end(request);
			setCookie(response, "", Duration.ZERO);
		}
		else if (authentication.getPrincipal() instanceof GoogleUser google) {
			start(google.account().personId(), google.getEmail(), request, response);
		}
	}

	@Override
	public boolean containsContext(HttpServletRequest request) {
		return token(request).isPresent();
	}

	private Optional<PortalUser> owner(String token) {
		return jdbc.sql("""
				select person_id, google_email from sign_in
				where token_hash = :hash and created_at > now() - make_interval(days => :days)
				""")
				.param("hash", Secrets.hash(token)).param("days", (int) LIFE.toDays())
				.query((row, i) -> new PortalUser(row.getObject("person_id", UUID.class),
						portal.adminEmail().equalsIgnoreCase(row.getString("google_email"))))
				.optional();
	}

	private void end(HttpServletRequest request) {
		token(request).ifPresent(token -> jdbc.sql("delete from sign_in where token_hash = :hash")
				.param("hash", Secrets.hash(token)).update());
	}

	private Optional<String> token(HttpServletRequest request) {
		return Optional.ofNullable(WebUtils.getCookie(request, cookieName)).map(Cookie::getValue);
	}

	private void setCookie(HttpServletResponse response, String value, Duration life) {
		response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(cookieName, value)
				.httpOnly(true).secure(secure).sameSite("Lax").path("/").maxAge(life).build().toString());
	}
}
