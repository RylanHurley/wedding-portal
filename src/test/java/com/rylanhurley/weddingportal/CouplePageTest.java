package com.rylanhurley.weddingportal;

import java.math.BigDecimal;
import java.util.UUID;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What the couple sees that nobody else does, plus links, payments and wedding details. */
class CouplePageTest extends PortalTest {

	private static final byte[] GIF = { 'G', 'I', 'F', '8', '9', 'a' };

	@Autowired
	PortalProperties portal;
	@Autowired
	TaskService tasks;
	@Autowired
	DocumentService documents;
	@Autowired
	FileService files;
	@Autowired
	LinkService links;
	@Autowired
	PaymentService payments;

	UUID wedding;
	PortalUser plannerUser;
	PortalUser sofia;
	PortalUser parent;

	@BeforeEach
	void oneWedding() throws Exception {
		wedding = wedding("Sofia & James");
		plannerUser = signIn("Planner");
		sofia = member("Sofia", wedding, Role.COUPLE);
		parent = member("Maria", wedding, Role.PARENT);
	}

	private String page(PortalUser user) throws Exception {
		return mvc.perform(get("/weddings/{w}", wedding).with(as(user))).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
	}

	private ResultActions change(UUID weddingId, String path, String... params) throws Exception {
		var request = post("/planner/weddings/" + weddingId + path).with(as(plannerUser)).with(csrf());
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mvc.perform(request);
	}

	@Test
	void theCardShowsTheEditedDetailsAndTheCountdown() throws Exception {
		change(wedding, "/details", "name", "Sofia & Jim", "date", portal.today().plusDays(10).toString(),
				"place", "The Glasshouse").andExpect(status().isFound());
		assertThat(page(sofia)).contains(">Jim<", "The Glasshouse", "<b>10</b>", "days to go");
		change(wedding, "/details", "name", "Sofia & Jim", "date", portal.today().toString(), "place", "");
		assertThat(page(sofia)).contains("Today's the day").doesNotContain("Glasshouse", "days to go");
	}

	@Test
	void parentsDoNotSeeTheCouplesMoneyToDosOrLinks() throws Exception {
		tasks.add(wedding, "Pick readings", null, true);
		tasks.add(wedding, "Call the florist", null, false);
		payments.add(wedding, "Deposit", new BigDecimal("1500"), null);
		links.add(wedding, "Mood board", "https://www.canva.com/x", Audience.COUPLE);
		links.add(wedding, "Hotel block", "https://example.com/hotel", Audience.EVERYONE);
		links.add(wedding, "My prices", "https://example.com/prices", Audience.PLANNER);
		assertThat(page(sofia)).contains("Pick readings", "$1,500.00", "Mood board", "Hotel block", "0 of 1 of your")
				.doesNotContain("Call the florist", "My prices");
		assertThat(page(parent)).contains("Hotel block")
				.doesNotContain("Pick readings", "Deposit", "Mood board", "My prices", "Call the florist");
	}

	@Test
	void anAgreementAsksAgainAfterANewVersion() throws Exception {
		UUID terms = documents.create(wedding, "Terms");
		documents.changeSettings(wedding, terms, "Terms", Audience.EVERYONE, true);
		documents.publish(wedding, terms, "one");
		assertThat(page(sofia)).contains("Needs your OK", "Read it and agree");
		assertThat(page(parent)).contains("Terms").doesNotContain("Needs your OK");
		documents.agree(Role.COUPLE, wedding, terms, 1, sofia.personId(), "Sofia");
		assertThat(page(sofia)).doesNotContain("Needs your OK");
		documents.publish(wedding, terms, "two");
		assertThat(page(sofia)).contains("Needs your OK");
	}

	@Test
	void onlyRealWebAddressesBecomeLinks() throws Exception {
		for (String bad : new String[] { "javascript:alert(1)", "http://example.com", "data:text/html,x", "canva.com",
				"https://", "" }) {
			change(wedding, "/links", "title", "x", "url", bad, "audience", "COUPLE")
					.andExpect(flash().attributeExists("linkProblem"));
		}
		assertThat(links.of(wedding)).isEmpty();
		change(wedding, "/links", "title", "Board", "url", "https://www.canva.com/design/a", "audience", "COUPLE");
		assertThat(links.of(wedding)).hasSize(1);
	}

	@Test
	void aPaymentShowsAsReceivedOnceThePlannerMarksIt() throws Exception {
		change(wedding, "/payments", "title", "Deposit", "amount", "500", "due", "2027-05-19");
		assertThat(page(sofia)).contains("Due May 19");
		UUID deposit = payments.of(wedding).getFirst().id();
		change(wedding, "/payments/" + deposit + "/received", "received", "true");
		assertThat(page(sofia)).contains("Received ").doesNotContain("Due May 19");
		change(wedding, "/payments", "title", "Bad", "amount", "-5").andExpect(status().isBadRequest());
		assertThat(payments.of(wedding)).hasSize(1);
	}

	@Test
	void linksAndPaymentsCannotBeTouchedThroughADifferentWedding() throws Exception {
		links.add(wedding, "Board", "https://www.canva.com", Audience.COUPLE);
		payments.add(wedding, "Deposit", BigDecimal.TEN, null);
		UUID other = wedding("Priya & Dan");
		String payment = "/payments/" + payments.of(wedding).getFirst().id();
		change(other, "/links/" + links.of(wedding).getFirst().id() + "/delete").andExpect(status().isNotFound());
		change(other, payment + "/delete").andExpect(status().isNotFound());
		change(other, payment + "/received", "received", "true").andExpect(status().isNotFound());
		assertThat(links.of(wedding)).hasSize(1);
		assertThat(payments.of(wedding).getFirst().isReceived()).isFalse();
	}

	@Test
	void aSavedPictureIsStillCheckedEveryTime() throws Exception {
		UUID picture = files.add(wedding, "roses.gif", GIF);
		files.share(wedding, picture, Audience.COUPLE);
		assertThat(page(sofia)).contains("alt=\"roses.gif\"");
		var open = get("/weddings/{w}/files/{f}", wedding, picture);
		var first = mvc.perform(open.with(as(sofia))).andReturn().getResponse();
		assertThat(first.getHeader("Cache-Control")).contains("no-cache", "private");
		var again = get("/weddings/{w}/files/{f}", wedding, picture).header("If-None-Match", first.getHeader("ETag"));
		mvc.perform(again.with(as(sofia))).andExpect(status().isNotModified());
		files.share(wedding, picture, Audience.PLANNER);
		mvc.perform(again.with(as(sofia))).andExpect(status().isNotFound());
	}
}
