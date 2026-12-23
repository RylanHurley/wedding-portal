package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.task.Task;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import com.rylanhurley.weddingportal.wedding.WeddingSummary;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Every wedding's to-dos on one calendar, for the planner. */
@Controller
class CalendarController {

	private final PlannerService planner;
	private final TaskService tasks;
	private final PortalProperties portal;

	CalendarController(PlannerService planner, TaskService tasks, PortalProperties portal) {
		this.planner = planner;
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
}
