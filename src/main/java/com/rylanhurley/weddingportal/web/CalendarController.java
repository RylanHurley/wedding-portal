package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.Task;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import com.rylanhurley.weddingportal.wedding.Wedding;
import com.rylanhurley.weddingportal.wedding.WeddingSummary;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** To-dos on a calendar: every wedding for the planner, their own for a couple. */
@Controller
class CalendarController {

	private final PlannerService planner;
	private final MemberService members;
	private final TaskService tasks;
	private final PortalProperties portal;

	CalendarController(PlannerService planner, MemberService members, TaskService tasks, PortalProperties portal) {
		this.planner = planner;
		this.members = members;
		this.tasks = tasks;
		this.portal = portal;
	}

	@GetMapping("/planner/calendar")
	String everyWedding(@RequestParam(required = false) YearMonth month, Model model) {
		LocalDate today = portal.today();
		YearMonth shown = MonthPage.pick(month, today);
		List<Task> due = tasks.between(MonthPage.firstDay(shown), MonthPage.lastDay(shown));
		Map<LocalDate, List<String>> days = planner.weddings().stream().filter(w -> w.weddingDate() != null)
				.collect(Collectors.groupingBy(WeddingSummary::weddingDate,
						Collectors.mapping(WeddingSummary::name, Collectors.toList())));
		model.addAttribute("page", MonthPage.of(shown, today, due, days, "/planner/calendar"));
		model.addAttribute("today", today);
		return "planner/calendar";
	}

	@GetMapping("/weddings/{weddingId}/calendar")
	String theirs(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId,
			@RequestParam(required = false) YearMonth month, Model model) {
		Wedding wedding = members.requireMember(user.personId(), weddingId).getWedding();
		LocalDate today = portal.today();
		Map<LocalDate, List<String>> day = wedding.getWeddingDate() == null ? Map.of()
				: Map.of(wedding.getWeddingDate(), List.of("Your wedding"));
		model.addAttribute("wedding", wedding);
		model.addAttribute("page", MonthPage.of(MonthPage.pick(month, today), today, tasks.forCouple(weddingId), day,
				"/weddings/" + weddingId + "/calendar"));
		model.addAttribute("today", today);
		return "client/calendar";
	}
}
