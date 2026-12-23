package com.rylanhurley.weddingportal.web;

import java.time.YearMonth;
import java.util.UUID;

import com.rylanhurley.weddingportal.web.CouplePages.Viewer;
import com.rylanhurley.weddingportal.wedding.Membership;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Lets the planner look at a wedding the way its couple does. Only looks: there is nothing here to submit to. */
@Controller
@RequestMapping("/planner/weddings/{weddingId}/preview")
class PreviewController {

	private final PlannerService planner;
	private final CouplePages pages;

	PreviewController(PlannerService planner, CouplePages pages) {
		this.planner = planner;
		this.pages = pages;
	}

	@GetMapping
	String wedding(@PathVariable UUID weddingId, Model model) {
		return pages.wedding(planner.wedding(weddingId), viewer(weddingId, model), model);
	}

	@GetMapping("/documents/{documentId}")
	String document(@PathVariable UUID weddingId, @PathVariable UUID documentId, Model model) {
		return pages.document(planner.wedding(weddingId), documentId, viewer(weddingId, model), model);
	}

	@GetMapping("/calendar")
	String calendar(@PathVariable UUID weddingId, @RequestParam(required = false) YearMonth month, Model model) {
		return pages.calendar(planner.wedding(weddingId), month, viewer(weddingId, model), model);
	}

	/** Agreements are per person, so this follows the first one who joined. */
	private Viewer viewer(UUID weddingId, Model model) {
		var person = planner.people(weddingId).stream().map(Membership::getPerson).findFirst();
		model.addAttribute("previewOf", person.map(p -> p.getName()).orElse(null));
		return Viewer.planner(person.map(p -> p.getId()).orElse(null), weddingId);
	}
}
