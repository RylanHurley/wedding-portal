package com.rylanhurley.weddingportal;

import com.rylanhurley.weddingportal.person.PortalUserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
public class SecurityConfig {

	private static final String CONTENT_SECURITY_POLICY = "default-src 'none'; style-src 'self'; img-src 'self'; "
			+ "font-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'";

	/** Anything not listed here is refused, so a new page is locked until someone decides who may open it. */
	@Bean
	SecurityFilterChain portalSecurity(HttpSecurity http, PortalUserService users) throws Exception {
		return http
				.authorizeHttpRequests(requests -> requests
						.requestMatchers("/", "/login", "/error", "/health", "/css/**").permitAll()
						.requestMatchers("/planner/**").hasRole("ADMIN")
						.requestMatchers("/join", "/weddings/**").hasRole("CLIENT")
						.requestMatchers("/home").authenticated()
						.anyRequest().denyAll())
				.oauth2Login(login -> login
						.loginPage("/login")
						.userInfoEndpoint(info -> info.oidcUserService(users))
						.defaultSuccessUrl("/home", true))
				.logout(logout -> logout.logoutSuccessUrl("/"))
				.headers(headers -> headers
						.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
						.referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN)))
				.build();
	}
}
