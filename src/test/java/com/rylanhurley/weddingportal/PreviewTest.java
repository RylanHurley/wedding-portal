package com.rylanhurley.weddingportal;

import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Pattern;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The planner's preview must be the couple's real page: nothing extra, nothing missing, nothing that can change it. */
class PreviewTest extends PortalTest {

	private static final byte[] GIF = { 'G', 'I', 'F', '8', '9', 'a' };

	@Autowired
	TaskService tasks;
	@Autowired
	DocumentService documents;
	@Autowired
	FileService files;

	UUID wedding;
	UUID contract;
	UUID draft;
	UUID photo;
	UUID secret;
	PortalUser boss;

	@BeforeEach
	void aWeddingWithSharedAndPrivateThings() throws Exception {
		boss = signIn("Planner");
		wedding = wedding("Sofia & James");
		planner.change(wedding, "Sofia & James", LocalDate.now().plusYears(1), "The barn");
		tasks.add(wedding, "Pick readings", null, true);
		tasks.add(wedding, "Far away", LocalDate.now().plusMonths(8), true);
		tasks.add(wedding, "Planner only task", null, false);
		contract = documents.create(wedding, "Contract");
		documents.changeSettings(wedding, contract, "Contract", Audience.COUPLE, true);
		documents.publish(wedding, contract, "The published words");
		documents.saveDraft(wedding, contract, "Unfinished words");
		draft = documents.create(wedding, "Not ready yet");
		photo = files.add(wedding, "Roses.gif", bytes(GIF));
		files.share(wedding, photo, Audience.COUPLE);
		secret = files.add(wedding, "Budget.gif", bytes(GIF));
	}

	private String page(PortalUser user, String path) throws Exception {
		return mvc.perform(get(path).with(as(user))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	/** Leaves out what is meant to differ: the banner, addresses, switched-off buttons, form tokens and the sign-out box. */
	private static String same(String html) {
		return html.replaceAll("(?s)<div class=\"preview\".*?</div>", "")
				.replaceAll("(?s)<details class=\"note\">.*?</details>", "")
				.replaceAll("/planner/weddings/([0-9a-f-]+)/preview", "/weddings/$1")
				.replaceAll("href=\"/(planner|weddings)\"", "").replaceAll(" disabled=\"disabled\"", "")
				.replaceAll("name=\"_csrf\" value=\"[^\"]+\"", "").replaceAll("\\s+", " ");
	}

	@Test
	void everyPreviewedPageIsTheCouplesOwnPage() throws Exception {
		PortalUser sofia = member("Sofia", wedding);
		for (String page : new String[] { "", "/documents/" + contract, "/calendar" }) {
			String theirs = page(sofia, "/weddings/" + wedding + page);
			String preview = page(boss, "/planner/weddings/" + wedding + "/preview" + page);
			assertThat(preview).contains("This is what Sofia sees.", "Back to planning");
			assertThat(theirs).doesNotContain("Preview.");
			assertThat(same(preview)).isEqualTo(same(theirs));
		}
	}

	@Test
	void whatIsNotSharedIsNotInThePreviewEither() throws Exception {
		String base = "/planner/weddings/" + wedding + "/preview";
		String preview = page(boss, base);
		assertThat(preview).contains("Pick readings", "Contract", "Roses.gif", "what the couple will see once they join")
				.doesNotContain("Planner only task", "Not ready yet", "Budget.gif");
		assertThat(page(boss, base + "/documents/" + contract)).contains("The published words").doesNotContain("Unfinished");
		mvc.perform(get(base + "/files/" + photo).with(as(boss))).andExpect(status().isOk());
		mvc.perform(get(base + "/files/" + secret).with(as(boss))).andExpect(status().isNotFound());
		mvc.perform(get(base + "/documents/" + draft).with(as(boss))).andExpect(status().isNotFound());
	}

	@Test
	void everyLinkInThePreviewOpensForThePlanner() throws Exception {
		String preview = page(boss, "/planner/weddings/" + wedding + "/preview");
		var links = Pattern.compile("(?:href|src)=\"(/[^\"]*)\"").matcher(preview);
		int checked = 0;
		while (links.find()) {
			assertThat(mvc.perform(get(links.group(1)).with(as(boss))).andReturn().getResponse().getStatus())
					.as(links.group(1)).isEqualTo(200);
			checked++;
		}
		assertThat(checked).isGreaterThan(6);
	}

	@Test
	void lookingCannotChangeAnything() throws Exception {
		String base = "/planner/weddings/" + wedding + "/preview";
		var buttons = Pattern.compile("<button[^>]*>").matcher(page(boss, base).replaceAll("(?s)<header.*?</header>", ""));
		int off = 0;
		while (buttons.find()) {
			assertThat(buttons.group()).contains("disabled");
			off++;
		}
		assertThat(off).isEqualTo(2);
		UUID task = tasks.forCouple(wedding).getFirst().id();
		assertThat(mvc.perform(post(base + "/tasks/" + task + "/done").with(as(boss)).with(csrf()).param("done", "true"))
				.andReturn().getResponse().getStatus()).isEqualTo(404);
		assertThat(mvc.perform(post(base + "/documents/" + contract + "/agree").with(as(boss)).with(csrf())
				.param("version", "1").param("name", "Forged")).andReturn().getResponse().getStatus()).isEqualTo(404);
		assertThat(tasks.forCouple(wedding)).noneMatch(t -> t.done());
		assertThat(documents.agreements(contract)).isEmpty();
	}
}
