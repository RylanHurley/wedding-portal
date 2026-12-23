package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import com.rylanhurley.weddingportal.wedding.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/planner")
class PlannerController {

	private final PlannerService planner;
	private final TaskService tasks;
	private final PrivateNoteService notes;
	private final DocumentService documents;
	private final PortalProperties portal;

	PlannerController(PlannerService planner, TaskService tasks, PrivateNoteService notes, DocumentService documents,
			PortalProperties portal) {
		this.planner = planner;
		this.tasks = tasks;
		this.notes = notes;
		this.documents = documents;
		this.portal = portal;
	}

	@GetMapping
	String weddings(Model model) {
		model.addAttribute("weddings", planner.weddings());
		model.addAttribute("tasks", tasks.open());
		model.addAttribute("today", portal.today());
		return "planner/weddings";
	}

	@PostMapping("/weddings")
	String create(@RequestParam @NotBlank @Size(max = 120) String name,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate date) {
		return "redirect:/planner/weddings/" + planner.create(name, date).getId();
	}

	@GetMapping("/weddings/{weddingId}")
	String wedding(@PathVariable UUID weddingId, Model model) {
		model.addAttribute("wedding", planner.wedding(weddingId));
		model.addAttribute("people", planner.people(weddingId));
		model.addAttribute("roles", Role.values());
		model.addAttribute("tasks", tasks.of(weddingId));
		model.addAttribute("notes", notes.of(weddingId));
		model.addAttribute("documents", documents.of(weddingId));
		model.addAttribute("today", portal.today());
		return "planner/wedding";
	}

	@PostMapping("/weddings/{weddingId}/code")
	String replaceJoinCode(@PathVariable UUID weddingId) {
		planner.replaceJoinCode(weddingId);
		return "redirect:/planner/weddings/{weddingId}";
	}

	@PostMapping("/weddings/{weddingId}/people/{membershipId}/role")
	String assignRole(@PathVariable UUID weddingId, @PathVariable UUID membershipId, @RequestParam Role role) {
		planner.assignRole(weddingId, membershipId, role);
		return "redirect:/planner/weddings/{weddingId}";
	}

	@PostMapping("/weddings/{weddingId}/people/{membershipId}/remove")
	String remove(@PathVariable UUID weddingId, @PathVariable UUID membershipId) {
		planner.remove(weddingId, membershipId);
		return "redirect:/planner/weddings/{weddingId}";
	}
}
