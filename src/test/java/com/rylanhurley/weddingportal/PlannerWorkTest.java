package com.rylanhurley.weddingportal;

import java.time.LocalDate;
import java.util.UUID;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** To-dos, private notes and documents, including who must not see them. */
class PlannerWorkTest extends PortalTest {

	@Autowired
	TaskService tasks;
	@Autowired
	PrivateNoteService notes;
	@Autowired
	DocumentService documents;
	@Autowired
	FileService files;
	@Autowired
	RequestMappingHandlerMapping requestMappingHandlerMapping;

	UUID wedding;
	UUID other;
	PortalUser plannerUser;
	PortalUser sofia;
	PortalUser parent;

	@BeforeEach
	void twoWeddings() throws Exception {
		wedding = wedding("Sofia & James");
		other = wedding("Priya & Dan");
		plannerUser = signIn("Planner");
		sofia = member("Sofia", wedding, Role.COUPLE);
		parent = member("Maria", wedding, Role.PARENT);
	}

	private ResultActions act(PortalUser user, String path, String... params) throws Exception {
		var call = post(path).with(as(user)).with(csrf());
		for (int i = 0; i < params.length; i += 2) {
			call.param(params[i], params[i + 1]);
		}
		return mvc.perform(call);
	}

	private ResultActions see(PortalUser user, String path) throws Exception {
		return mvc.perform(get(path).with(as(user)));
	}

	private UUID published(Audience audience, String text) {
		UUID id = documents.create(wedding, "Timeline");
		documents.changeSettings(wedding, id, "Timeline", audience, true);
		documents.publish(wedding, id, text);
		return id;
	}

	private String planner(UUID document) {
		return "/planner/weddings/" + wedding + "/documents/" + document;
	}

	private String client(UUID document) {
		return "/weddings/" + wedding + "/documents/" + document;
	}

	@Test
	void noWeddingPageOpensForSomeoneInAnotherWedding() throws Exception {
		PortalUser priya = member("Priya", other, Role.COUPLE);
		UUID document = published(Audience.EVERYONE, "secret plan");
		tasks.add(wedding, "Pick a cake", null, true);
		UUID task = tasks.of(wedding).getFirst().id();
		UUID file = files.add(wedding, "budget.pdf", new byte[] { 1 });
		files.share(wedding, file, Audience.EVERYONE);
		int checked = 0;
		for (var route : requestMappingHandlerMapping.getHandlerMethods().keySet()) {
			for (String path : route.getPatternValues()) {
				if (!path.startsWith("/weddings/{weddingId}")) {
					continue;
				}
				for (var method : route.getMethodsCondition().getMethods()) {
					String url = path.replace("{weddingId}", wedding.toString())
							.replace("{documentId}", document.toString()).replace("{taskId}", task.toString())
							.replace("{fileId}", file.toString());
					assertThat(url).as("this test must know every id in %s", path).doesNotContain("{");
					mvc.perform(request(HttpMethod.valueOf(method.name()), url).with(as(priya)).with(csrf())
							.param("done", "true").param("version", "1").param("name", "Priya"))
							.andExpect(status().isNotFound());
					checked++;
				}
			}
		}
		assertThat(checked).isGreaterThanOrEqualTo(5);
		assertThat(tasks.of(wedding).getFirst().done()).isFalse();
		assertThat(documents.agreements(document)).isEmpty();
	}

	@Test
	void privateNotesNeverReachAClientPage() throws Exception {
		notes.add(wedding, "their mom is hard to deal with");
		UUID document = published(Audience.EVERYONE, "plan");
		see(plannerUser, "/planner/weddings/" + wedding).andExpect(content().string(containsString("hard to deal with")));
		for (PortalUser client : new PortalUser[] { sofia, parent }) {
			for (String page : new String[] { "/weddings", "/weddings/" + wedding, client(document) }) {
				see(client, page).andExpect(content().string(not(containsString("hard to deal with"))));
			}
		}
	}

	@Test
	void clientsKeepSeeingThePublishedVersionWhileThePlannerDrafts() throws Exception {
		UUID document = documents.create(wedding, "Timeline");
		act(plannerUser, planner(document) + "/draft", "text", "first try");
		see(sofia, client(document)).andExpect(status().isNotFound());
		see(sofia, "/weddings/" + wedding).andExpect(content().string(not(containsString("Timeline"))));

		act(plannerUser, planner(document) + "/publish", "text", "ceremony at 3");
		act(plannerUser, planner(document) + "/draft", "text", "ceremony at 4");
		see(plannerUser, planner(document)).andExpect(content().string(containsString("ceremony at 4")));
		see(sofia, client(document)).andExpect(content().string(containsString("ceremony at 3")))
				.andExpect(content().string(not(containsString("ceremony at 4"))));

		act(plannerUser, planner(document) + "/publish", "text", "ceremony at 4");
		see(sofia, client(document)).andExpect(content().string(containsString("ceremony at 4")));
		assertThat(documents.get(wedding, document).version()).isEqualTo(2);
	}

	@Test
	void throwingAwayADraftBringsBackThePublishedText() throws Exception {
		UUID document = published(Audience.COUPLE, "good");
		documents.saveDraft(wedding, document, "bad idea");
		act(plannerUser, planner(document) + "/discard");
		assertThat(documents.get(wedding, document).editorText()).isEqualTo("good");
		act(plannerUser, planner(documents.create(wedding, "Never published")) + "/discard")
				.andExpect(status().isNotFound());
	}

	@Test
	void parentsCannotOpenCoupleOnlyDocumentsAndNobodyOpensHiddenOnes() throws Exception {
		UUID document = published(Audience.COUPLE, "budget");
		see(sofia, client(document)).andExpect(status().isOk());
		see(parent, client(document)).andExpect(status().isNotFound());
		see(parent, "/weddings/" + wedding).andExpect(content().string(not(containsString("Timeline"))));

		act(plannerUser, planner(document) + "/settings", "title", "Timeline", "audience", "EVERYONE");
		see(parent, client(document)).andExpect(status().isOk());
		act(plannerUser, planner(document) + "/settings", "title", "Timeline", "audience", "PLANNER");
		see(sofia, client(document)).andExpect(status().isNotFound());
	}

	@Test
	void anAgreementCountsOnlyForTheVersionTheyRead() throws Exception {
		UUID document = published(Audience.EVERYONE, "version one terms");
		documents.publish(wedding, document, "version two terms");
		act(sofia, client(document) + "/agree", "version", "1", "name", "Sofia Reyes");
		assertThat(documents.agreements(document)).isEmpty();

		act(sofia, client(document) + "/agree", "version", "2", "name", "Sofia Reyes");
		act(sofia, client(document) + "/agree", "version", "2", "name", "Changed Name");
		assertThat(documents.agreements(document)).singleElement().satisfies(a -> {
			assertThat(a.number()).isEqualTo(2);
			assertThat(a.typedName()).isEqualTo("Sofia Reyes");
		});
		see(sofia, client(document)).andExpect(content().string(containsString("You agreed as Sofia Reyes")));

		documents.publish(wedding, document, "version three terms");
		see(sofia, client(document)).andExpect(content().string(containsString("I agree")));
		act(parent, client(document) + "/agree", "version", "3", "name", "Maria").andExpect(status().isNotFound());
		assertThat(documents.agreements(document)).hasSize(1);
	}

	@Test
	void datesUseThePlannersTimeZoneNotTheServers() throws Exception {
		UUID document = published(Audience.COUPLE, "terms");
		act(sofia, client(document) + "/agree", "version", "1", "name", "Sofia");
		jdbc.sql("update document_version set published_at = '2027-01-02T03:00:00Z'").update();
		jdbc.sql("update agreement set agreed_at = '2027-01-03T03:00:00Z'").update();
		see(sofia, client(document)).andExpect(content().string(containsString("Updated January 1, 2027")))
				.andExpect(content().string(containsString("on January 2, 2027")));
	}

	@Test
	void aDocumentSomeoneAgreedToCannotBeDeleted() throws Exception {
		UUID document = published(Audience.COUPLE, "terms");
		act(sofia, client(document) + "/agree", "version", "1", "name", "Sofia");
		act(plannerUser, planner(document) + "/delete");
		assertThat(documents.agreements(document)).hasSize(1);

		UUID unsigned = published(Audience.COUPLE, "draft");
		act(plannerUser, planner(unsigned) + "/delete");
		see(plannerUser, planner(unsigned)).andExpect(status().isNotFound());
	}

	@Test
	void coupleCanTickOnlyTheirOwnToDosAndParentsNone() throws Exception {
		tasks.add(wedding, "Call the florist", null, false);
		see(sofia, "/weddings/" + wedding).andExpect(content().string(not(containsString("florist"))));
		UUID plannersTask = tasks.of(wedding).getFirst().id();
		tasks.add(wedding, "Send the guest count", null, true);
		act(sofia, "/weddings/" + wedding + "/tasks/" + plannersTask + "/done", "done", "true")
				.andExpect(status().isNotFound());
		tasks.delete(wedding, plannersTask);

		String done = "/weddings/" + wedding + "/tasks/" + tasks.of(wedding).getFirst().id() + "/done";
		see(parent, "/weddings/" + wedding).andExpect(content().string(not(containsString("guest count"))));
		act(parent, done, "done", "true").andExpect(status().isNotFound());
		assertThat(tasks.open()).hasSize(1);
		act(sofia, done, "done", "true").andExpect(status().isFound());
		assertThat(tasks.open()).isEmpty();
	}

	@Test
	void plannerHomeListsOpenToDosFromEveryWeddingByDate() throws Exception {
		LocalDate today = LocalDate.now();
		String path = "/planner/weddings/";
		act(plannerUser, path + wedding + "/tasks", "title", "Later", "due", today.plusDays(30).toString());
		act(plannerUser, path + other + "/tasks", "title", "Overdue", "due", today.minusDays(3).toString());
		act(plannerUser, path + other + "/tasks", "title", "No date");
		assertThat(tasks.open()).extracting(t -> t.title()).containsExactly("Overdue", "Later", "No date");
		see(plannerUser, "/planner").andExpect(content().string(containsString("Late</strong>")))
				.andExpect(content().string(containsString("Priya &amp; Dan")));
	}

	@Test
	void nothingCanBeChangedThroughADifferentWedding() throws Exception {
		UUID document = published(Audience.COUPLE, "text");
		tasks.add(wedding, "Task", null, true);
		notes.add(wedding, "note");
		String wrong = "/planner/weddings/" + other;
		String task = wrong + "/tasks/" + tasks.of(wedding).getFirst().id();
		String note = wrong + "/notes/" + notes.of(wedding).getFirst().id();
		String doc = wrong + "/documents/" + document;
		act(plannerUser, task + "/done", "done", "true").andExpect(status().isNotFound());
		act(plannerUser, task + "/delete").andExpect(status().isNotFound());
		act(plannerUser, note, "body", "changed").andExpect(status().isNotFound());
		act(plannerUser, note + "/delete").andExpect(status().isNotFound());
		act(plannerUser, doc + "/draft", "text", "changed").andExpect(status().isNotFound());
		act(plannerUser, doc + "/publish", "text", "changed").andExpect(status().isNotFound());
		act(plannerUser, doc + "/settings", "title", "x", "audience", "EVERYONE").andExpect(status().isNotFound());
		act(plannerUser, doc + "/delete").andExpect(status().isNotFound());
		assertThat(documents.get(wedding, document).version()).isEqualTo(1);
		assertThat(notes.of(wedding)).singleElement().satisfies(n -> assertThat(n.body()).isEqualTo("note"));
	}
}
