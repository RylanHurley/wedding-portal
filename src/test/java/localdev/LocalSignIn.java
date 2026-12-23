package localdev;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;

import javax.imageio.ImageIO;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.person.AccountService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.person.SignIns;
import com.rylanhurley.weddingportal.site.Site;
import com.rylanhurley.weddingportal.site.SiteService;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import com.rylanhurley.weddingportal.wedding.Wedding;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Made-up people and a sign-in page that skips Google. Local use only. */
@Configuration
class LocalSignIn {

	static final String PLANNER_EMAIL = "planner@example.com";
	private static final List<String> PEOPLE = List.of("Planner", "Sofia", "James", "Stranger");

	@Bean
	@Order(1)
	SecurityFilterChain localSignInSecurity(HttpSecurity http) throws Exception {
		return http.securityMatcher("/dev-login/**")
				.authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
				.csrf(csrf -> csrf.ignoringRequestMatchers("/dev-login/mail"))
				.build();
	}

	@Bean
	ApplicationRunner madeUpWeddings(AccountService users, PlannerService planner, MemberService members,
			TaskService tasks, PrivateNoteService notes, DocumentService documents, FileService files, LinkService links,
			PaymentService payments, SiteService site) {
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
			documents.changeSettings(first.getId(), timeline, "Wedding day timeline", Audience.COUPLE, false);
			documents.publish(first.getId(), timeline, "2:00  Photos\n3:30  Guests arrive\n4:00  Ceremony\n5:00  Dinner");
			documents.saveDraft(first.getId(), timeline, "2:00  Photos\n3:30  Guests arrive\n4:30  Ceremony\n5:30  Dinner");
			UUID contract = documents.create(first.getId(), "Planning agreement");
			documents.changeSettings(first.getId(), contract, "Planning agreement", Audience.COUPLE, true);
			documents.publish(first.getId(), contract, "Sample agreement text for the local version.");
			files.share(first.getId(), files.add(first.getId(), "Garden roses.png", new ByteArrayResource(picture(0xEDBDC5, 0x7D9883))), Audience.COUPLE);
			files.share(first.getId(), files.add(first.getId(), "Candlelight.png", new ByteArrayResource(picture(0xE9B865, 0x4A3C36))), Audience.COUPLE);
			files.share(first.getId(), files.add(first.getId(), "Linen.png", new ByteArrayResource(picture(0xF3E9D8, 0xC7A47A))), Audience.COUPLE);
			members.join(signIn(users, "Sofia").personId(), first.getJoinCode());
			site.save(new Site("Juniper & Vale", "Weddings and private events", """
					We plan weddings that feel like the two of you, from the first idea to the last dance.

					Everything lives in one private place, so you always know what's next.""", "hello@example.com",
					"(555) 010-0199", "https://www.instagram.com/example", "https://www.facebook.com/example",
					"https://www.tiktok.com/@example", ""));
			site.changePhoto(new ByteArrayResource(picture(0xF1D9C9, 0x5E7F6B)));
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

	static PortalUser signIn(AccountService users, String name) {
		Instant now = Instant.now();
		Map<String, Object> claims = Map.of("iss", "https://accounts.google.com", "sub", name, "name", name,
				"email", name.toLowerCase() + "@example.com", "email_verified", true);
		return users.withGoogle(new DefaultOidcUser(List.of(), new OidcIdToken("local", now, now.plusSeconds(3600), claims)));
	}

	@RestController
	static class Page {

		private final AccountService users;
		private final SignIns signIns;
		private final Deque<Map<String, Object>> mails = new ConcurrentLinkedDeque<>();

		Page(AccountService users, SignIns signIns) {
			this.users = users;
			this.signIns = signIns;
		}

		@GetMapping(path = "/dev-login", produces = "text/html")
		String choose() {
			StringBuilder page = new StringBuilder("<h1>Local only: sign in as</h1><ul>");
			PEOPLE.forEach(name -> page.append("<li><a href='/dev-login/%1$s'>%1$s</a></li>".formatted(name)));
			return page.append("</ul>").toString();
		}

		/** Stands in for the email service. */
		@PostMapping("/dev-login/mail")
		void receive(@RequestBody Map<String, Object> mail) {
			mails.addFirst(mail);
		}

		@GetMapping(path = "/dev-login/mail", produces = "text/plain;charset=utf-8")
		String inbox() {
			StringBuilder page = new StringBuilder("Local inbox, newest first\n");
			mails.forEach(mail -> page.append("\nTo: %s\n%s\n".formatted(mail.get("to"), mail.get("text"))));
			return page.toString();
		}

		@GetMapping("/dev-login/{name}")
		void signInAs(@PathVariable String name, HttpServletRequest request, HttpServletResponse response)
				throws Exception {
			if (!PEOPLE.contains(name)) {
				response.sendError(404);
				return;
			}
			signIns.start(signIn(users, name).personId(), name.toLowerCase() + "@example.com", request, response);
			response.sendRedirect("/home");
		}
	}
}
