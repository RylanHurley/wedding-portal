package localdev;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.person.PortalUserService;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import com.rylanhurley.weddingportal.wedding.Role;
import com.rylanhurley.weddingportal.wedding.Wedding;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Made-up people and a sign-in page that skips Google. Local use only. */
@Configuration
class LocalSignIn {

	static final String PLANNER_EMAIL = "planner@example.com";
	private static final List<String> PEOPLE = List.of("Planner", "Sofia", "Maria", "Jake", "Stranger");

	@Bean
	@Order(1)
	SecurityFilterChain localSignInSecurity(HttpSecurity http) throws Exception {
		return http.securityMatcher("/dev-login/**")
				.authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
				.build();
	}

	@Bean
	ApplicationRunner madeUpWeddings(PortalUserService users, PlannerService planner, MemberService members) {
		return args -> {
			Wedding first = planner.create("Sofia & James", LocalDate.of(2027, 6, 19));
			planner.create("Priya & Dan", LocalDate.of(2027, 8, 7));
			members.join(signIn(users, "Sofia").personId(), first.getJoinCode());
			members.join(signIn(users, "Maria").personId(), first.getJoinCode());
			planner.people(first.getId()).stream().filter(m -> m.getPerson().getName().equals("Sofia"))
					.forEach(m -> planner.assignRole(first.getId(), m.getId(), Role.COUPLE));
		};
	}

	static PortalUser signIn(PortalUserService users, String name) {
		Instant now = Instant.now();
		Map<String, Object> claims = Map.of("iss", "https://accounts.google.com", "sub", name, "name", name,
				"email", name.toLowerCase() + "@example.com", "email_verified", true);
		return users.signIn(new DefaultOidcUser(List.of(), new OidcIdToken("local", now, now.plusSeconds(3600), claims)));
	}

	@RestController
	static class Page {

		private final PortalUserService users;

		Page(PortalUserService users) {
			this.users = users;
		}

		@GetMapping(path = "/dev-login", produces = "text/html")
		String choose() {
			StringBuilder page = new StringBuilder("<h1>Local only: sign in as</h1><ul>");
			PEOPLE.forEach(name -> page.append("<li><a href='/dev-login/%1$s'>%1$s</a></li>".formatted(name)));
			return page.append("</ul>").toString();
		}

		@GetMapping("/dev-login/{name}")
		void signInAs(@PathVariable String name, HttpServletRequest request, HttpServletResponse response)
				throws Exception {
			if (!PEOPLE.contains(name)) {
				response.sendError(404);
				return;
			}
			PortalUser user = signIn(users, name);
			SecurityContext context = SecurityContextHolder.createEmptyContext();
			context.setAuthentication(new OAuth2AuthenticationToken(user, user.getAuthorities(), "google"));
			new HttpSessionSecurityContextRepository().saveContext(context, request, response);
			response.sendRedirect("/home");
		}
	}
}
