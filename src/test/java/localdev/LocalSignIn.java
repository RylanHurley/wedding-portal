package localdev;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.person.PortalUserService;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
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
	ApplicationRunner madeUpWeddings(PortalUserService users, PlannerService planner, MemberService members,
			TaskService tasks, PrivateNoteService notes, DocumentService documents, FileService files, LinkService links,
			PaymentService payments) {
		return args -> {
			Wedding first = planner.create("Sofia & James", LocalDate.of(2027, 6, 19));
			UUID second = planner.create("Priya & Dan", LocalDate.of(2027, 8, 7)).getId();
			LocalDate today = LocalDate.now();
			tasks.add(first.getId(), "Send the final guest count", today.plusDays(12), true);
			tasks.add(first.getId(), "Choose your ceremony readings", today.plusDays(40), true);
			tasks.add(first.getId(), "Pick your colors", null, true);
			tasks.forCouple(first.getId()).stream().filter(task -> task.dueDate() == null)
					.forEach(task -> tasks.setDone(first.getId(), task.id(), true));
			planner.change(first.getId(), "Sofia & James", LocalDate.of(2027, 6, 19), "The Glasshouse, 4:00 pm");
			links.add(first.getId(), "Open the board in Canva", "https://www.canva.com", Audience.COUPLE);
			payments.add(first.getId(), "Deposit", new BigDecimal("500"), today.minusDays(30));
			payments.of(first.getId()).forEach(payment -> payments.setReceived(first.getId(), payment.id(), true));
			payments.add(first.getId(), "Final payment", new BigDecimal("1500"), LocalDate.of(2027, 5, 19));
			tasks.add(first.getId(), "Book the florist", today.minusDays(2), false);
			tasks.add(second, "Tour two venues", today.plusDays(5), false);
			notes.add(first.getId(), "Outdoor ceremony. Ask about a tent before spring.");
			UUID timeline = documents.create(first.getId(), "Wedding day timeline");
			documents.changeSettings(first.getId(), timeline, "Wedding day timeline", Audience.EVERYONE, false);
			documents.publish(first.getId(), timeline, "2:00  Photos\n3:30  Guests arrive\n4:00  Ceremony\n5:00  Dinner");
			documents.saveDraft(first.getId(), timeline, "2:00  Photos\n3:30  Guests arrive\n4:30  Ceremony\n5:30  Dinner");
			UUID contract = documents.create(first.getId(), "Planning agreement");
			documents.changeSettings(first.getId(), contract, "Planning agreement", Audience.COUPLE, true);
			documents.publish(first.getId(), contract, "Sample agreement text for the local version.");
			files.share(first.getId(), files.add(first.getId(), "Garden roses.png", picture(0xEDBDC5, 0x7D9883)), Audience.EVERYONE);
			files.share(first.getId(), files.add(first.getId(), "Candlelight.png", picture(0xE9B865, 0x4A3C36)), Audience.EVERYONE);
			files.share(first.getId(), files.add(first.getId(), "Linen.png", picture(0xF3E9D8, 0xC7A47A)), Audience.COUPLE);
			members.join(signIn(users, "Sofia").personId(), first.getJoinCode());
			members.join(signIn(users, "Maria").personId(), first.getJoinCode());
			planner.people(first.getId()).stream().filter(m -> m.getPerson().getName().equals("Sofia"))
					.forEach(m -> planner.assignRole(first.getId(), m.getId(), Role.COUPLE));
		};
	}

	private static byte[] picture(int from, int to) throws IOException {
		BufferedImage image = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
		var brush = image.createGraphics();
		brush.setPaint(new GradientPaint(0, 0, new Color(from), 900, 700, new Color(to)));
		brush.fillRect(0, 0, 900, 700);
		var bytes = new ByteArrayOutputStream();
		ImageIO.write(image, "png", bytes);
		return bytes.toByteArray();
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
