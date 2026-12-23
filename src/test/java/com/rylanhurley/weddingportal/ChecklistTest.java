package com.rylanhurley.weddingportal;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.ChecklistItem.Unit;
import com.rylanhurley.weddingportal.task.ChecklistService;
import com.rylanhurley.weddingportal.task.Task;
import com.rylanhurley.weddingportal.task.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The steps every wedding starts with, how their dates follow the wedding, and the calendar. Undone after each test. */
@Transactional
class ChecklistTest extends PortalTest {

	@Autowired
	ChecklistService checklist;
	@Autowired
	TaskService tasks;
	@Autowired
	PortalProperties portal;

	PortalUser boss;
	LocalDate today;

	@BeforeEach
	void shortChecklist() {
		boss = signIn("Planner");
		today = portal.today();
		jdbc.sql("delete from checklist_item").update();
		checklist.add("Book the venue", 12, Unit.MONTHS, false);
		checklist.add("Buy the rings", 3, Unit.MONTHS, true);
		checklist.add("Confirm vendors", 2, Unit.WEEKS, false);
		checklist.add("Pack the kit", 1, Unit.DAYS, false);
		checklist.add("Pick a song", null, Unit.MONTHS, true);
	}

	private LocalDate due(UUID wedding, String title) {
		return tasks.of(wedding).stream().filter(t -> t.title().equals(title)).findFirst().orElseThrow().dueDate();
	}

	private UUID id(UUID wedding, String title) {
		return tasks.of(wedding).stream().filter(t -> t.title().equals(title)).findFirst().orElseThrow().id();
	}

	private ResultActions submit(PortalUser user, String page, String... params) throws Exception {
		var request = post(page).with(as(user)).with(csrf());
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mvc.perform(request);
	}

	@Test
	void everyNewWeddingGetsTheSameStepsDatedFromItsDay() throws Exception {
		LocalDate day = today.plusMonths(18);
		String page = submit(boss, "/planner/weddings", "name", "Sofia & James", "date", day.toString())
				.andReturn().getResponse().getRedirectedUrl();
		UUID wedding = UUID.fromString(page.substring(page.lastIndexOf('/') + 1));
		assertThat(tasks.of(wedding)).hasSize(5);
		assertThat(due(wedding, "Book the venue")).isEqualTo(day.minusMonths(12));
		assertThat(due(wedding, "Buy the rings")).isEqualTo(day.minusMonths(3));
		assertThat(due(wedding, "Confirm vendors")).isEqualTo(day.minusDays(14));
		assertThat(due(wedding, "Pack the kit")).isEqualTo(day.minusDays(1));
		assertThat(due(wedding, "Pick a song")).isNull();
		assertThat(tasks.forCouple(wedding)).extracting(Task::title).containsExactly("Buy the rings", "Pick a song");
	}

	@Test
	void aWeddingTwoMonthsAwayDoesNotStartOutLate() throws Exception {
		UUID wedding = planner.create("Soon & Sooner", today.plusMonths(2)).getId();
		assertThat(due(wedding, "Book the venue")).isNull();
		assertThat(due(wedding, "Buy the rings")).isNull();
		assertThat(due(wedding, "Confirm vendors")).isEqualTo(today.plusMonths(2).minusDays(14));
		assertThat(tasks.of(wedding)).noneMatch(task -> task.isLate(today));
		mvc.perform(get("/planner").with(as(boss))).andExpect(content().string(not(containsString("Book the venue"))));
		mvc.perform(get("/planner/weddings/" + wedding).with(as(boss)))
				.andExpect(content().string(containsString("Later, or no date yet (5)")));
	}

	@Test
	void theDatesAppearOnceTheWeddingHasOneAndMoveWithIt() {
		UUID wedding = planner.create("No & Date", null).getId();
		assertThat(tasks.of(wedding)).allMatch(task -> task.dueDate() == null);

		LocalDate day = today.plusMonths(18);
		planner.change(wedding, "No & Date", day, null);
		assertThat(due(wedding, "Book the venue")).isEqualTo(day.minusMonths(12));
		planner.change(wedding, "No & Date", day.plusDays(7), "The barn");
		assertThat(due(wedding, "Book the venue")).isEqualTo(day.plusDays(7).minusMonths(12));
		planner.change(wedding, "No & Date", null, null);
		assertThat(due(wedding, "Book the venue")).isNull();
	}

	@Test
	void aDateShePickedStaysPutAndSoDoesAnythingDone() throws Exception {
		LocalDate day = today.plusMonths(18);
		UUID wedding = planner.create("Sofia & James", day).getId();
		String task = "/planner/weddings/" + wedding + "/tasks/";
		LocalDate picked = today.plusDays(9);
		submit(boss, task + id(wedding, "Book the venue"), "title", "Book the barn", "due", picked.toString());
		submit(boss, task + id(wedding, "Buy the rings"), "title", "Buy both rings", "forCouple", "true", "due",
				day.minusMonths(3).toString());
		tasks.setDone(wedding, id(wedding, "Pack the kit"), true);
		tasks.add(wedding, "Typed by hand", today.plusDays(3), false);

		planner.change(wedding, "Sofia & James", day.plusMonths(1), null);
		assertThat(due(wedding, "Book the barn")).isEqualTo(picked);
		assertThat(due(wedding, "Buy both rings")).as("only the words changed").isEqualTo(day.plusMonths(1).minusMonths(3));
		assertThat(due(wedding, "Pack the kit")).isEqualTo(day.minusDays(1));
		assertThat(due(wedding, "Typed by hand")).isEqualTo(today.plusDays(3));
	}

	@Test
	void somethingLateStaysLateWhenTheWeddingMovesADay() {
		LocalDate day = today.plusMonths(18);
		UUID wedding = planner.create("Sofia & James", day).getId();
		jdbc.sql("update task set due_date = :late where title = 'Book the venue'").param("late", today.minusDays(5)).update();
		planner.change(wedding, "Sofia & James", today.plusMonths(12).minusDays(4), null);
		assertThat(due(wedding, "Book the venue")).isBefore(today);
	}

	@Test
	void changingTheListOnlyChangesTheNextWeddings() throws Exception {
		UUID before = planner.create("First & Wedding", null).getId();
		UUID venue = checklist.items().getFirst().id();
		submit(boss, "/planner/checklist/" + venue, "title", "Tour three venues", "amount", "11", "unit", "MONTHS")
				.andExpect(redirectedUrl("/planner/checklist"));
		submit(boss, "/planner/checklist", "title", "Write a card", "amount", "", "forCouple", "true");
		submit(boss, "/planner/checklist/" + checklist.items().get(1).id() + "/delete");
		assertThat(checklist.items()).extracting(i -> i.title() + ": " + i.when()).containsExactly(
				"Tour three venues: 11 months before", "Confirm vendors: 2 weeks before", "Pack the kit: 1 day before",
				"Pick a song: Any time", "Write a card: Any time");
		assertThat(tasks.of(before)).extracting(Task::title).contains("Book the venue", "Buy the rings");
		UUID after = planner.create("Second & Wedding", null).getId();
		assertThat(tasks.of(after)).extracting(Task::title).containsExactlyInAnyOrder("Tour three venues",
				"Confirm vendors", "Pack the kit", "Pick a song", "Write a card");
	}

	@Test
	void aBadStepIsRefused() throws Exception {
		for (String[] bad : List.of(new String[] { "title", " " }, new String[] { "title", "x", "amount", "0" },
				new String[] { "title", "x", "amount", "1000" }, new String[] { "title", "x", "amount", "two" },
				new String[] { "title", "x", "amount", "2", "unit", "YEARS" })) {
			submit(boss, "/planner/checklist", bad).andExpect(status().isBadRequest());
		}
		submit(boss, "/planner/checklist/" + UUID.randomUUID(), "title", "x").andExpect(status().isNotFound());
		assertThat(checklist.items()).hasSize(5);
	}

	@Test
	void thePlannersCalendarShowsEveryWeddingAndTheCouplesShowsTheirs() throws Exception {
		LocalDate day = LocalDate.of(today.getYear() + 1, 10, 16);
		UUID wedding = planner.create("Sofia & James", day).getId();
		tasks.add(wedding, "Secret surprise", day.minusDays(3), false);
		tasks.add(wedding, "Steam the veil", day.minusDays(2), true);
		UUID other = planner.create("Priya & Dan", day.plusDays(1)).getId();
		tasks.add(other, "Dans speech", day.minusDays(2), true);
		PortalUser sofia = signIn("Sofia");
		join(sofia, wedding);
		String month = "?month=" + YearMonth.from(day);

		mvc.perform(get("/planner/calendar" + month).with(as(boss))).andExpect(content().string(containsString("October")))
				.andExpect(content().string(containsString("Secret surprise")))
				.andExpect(content().string(containsString("Dans speech")))
				.andExpect(content().string(containsString("Priya &amp; Dan</p>")));
		mvc.perform(get("/weddings/" + wedding + "/calendar" + month).with(as(sofia)))
				.andExpect(content().string(containsString("Your wedding</p>")))
				.andExpect(content().string(containsString("Steam the veil")))
				.andExpect(content().string(not(containsString("Secret surprise"))))
				.andExpect(content().string(not(containsString("Confirm vendors"))))
				.andExpect(content().string(not(containsString("Dan"))));
		mvc.perform(get("/weddings/" + other + "/calendar").with(as(sofia))).andExpect(status().isNotFound());
	}

	@Test
	void theCalendarTurnsPagesAndIgnoresNonsense() throws Exception {
		int year = today.getYear() + 1;
		mvc.perform(get("/planner/calendar?month=" + year + "-01").with(as(boss)))
				.andExpect(content().string(containsString("month=" + (year - 1) + "-12")))
				.andExpect(content().string(containsString("month=" + year + "-02")));
		mvc.perform(get("/planner/calendar?month=soon").with(as(boss))).andExpect(status().isBadRequest());
		mvc.perform(get("/planner/calendar?month=9999-01").with(as(boss))).andExpect(status().isNotFound());
		mvc.perform(get("/planner/calendar").with(as(boss))).andExpect(status().isOk());
	}
}
