package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;
import java.util.UUID;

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

	PlannerController(PlannerService planner) {
		this.planner = planner;
	}

	@GetMapping
	String weddings(Model model) {
		model.addAttribute("weddings", planner.weddings());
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
