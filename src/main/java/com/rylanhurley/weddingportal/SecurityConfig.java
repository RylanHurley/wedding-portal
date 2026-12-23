package com.rylanhurley.weddingportal;

import com.rylanhurley.weddingportal.person.AccountService;
import com.rylanhurley.weddingportal.person.SignIns;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.firewall.StrictHttpFirewall;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
public class SecurityConfig {

	private static final String CONTENT_SECURITY_POLICY = "default-src 'none'; style-src 'self'; img-src 'self'; "
			+ "font-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'";

	/** Anything not listed here is refused, so a new page is locked until someone decides who may open it. */
	@Bean
	SecurityFilterChain portalSecurity(HttpSecurity http, AccountService accounts, SignIns signIns,
			CookieCsrfTokenRepository formTokens) throws Exception {
		return http
				.authorizeHttpRequests(requests -> requests
						.requestMatchers("/", "/photo", "/login", "/login/email", "/login/code", "/join", "/join/account",
								"/error", "/health", "/css/**").permitAll()
						.requestMatchers("/planner/**").hasRole("ADMIN")
						.requestMatchers("/weddings/**").hasRole("CLIENT")
						.requestMatchers("/home", "/sign-out-everywhere").authenticated()
						.anyRequest().denyAll())
				.securityContext(context -> context.securityContextRepository(signIns))
				.csrf(csrf -> csrf.csrfTokenRepository(formTokens))
				.requestCache(cache -> cache.disable())
				.oauth2Login(login -> login
						.loginPage("/login")
						.userInfoEndpoint(info -> info.oidcUserService(accounts))
						.defaultSuccessUrl("/home", true))
				.logout(logout -> logout.logoutSuccessUrl("/"))
				.headers(headers -> headers
						.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
						.referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN)))
				.build();
	}

	/** The database can't store the null character and no keyboard types it, so a form that has one is turned away. */
	@Bean
	StrictHttpFirewall firewall() {
		var firewall = new StrictHttpFirewall();
		firewall.setAllowedParameterValues(value -> value == null || value.indexOf('\0') < 0);
		return firewall;
	}

	/** Proof that a form came from this site. Kept in a cookie, so a page left open still saves after a restart. */
	@Bean
	CookieCsrfTokenRepository formTokens(@Value("${server.servlet.session.cookie.secure}") boolean secure) {
		var tokens = new CookieCsrfTokenRepository();
		tokens.setCookieName(SignIns.cookieName("form", secure));
		tokens.setCookieCustomizer(cookie -> cookie.secure(secure).sameSite("Lax").path("/").maxAge(SignIns.LIFE));
		return tokens;
	}
}
