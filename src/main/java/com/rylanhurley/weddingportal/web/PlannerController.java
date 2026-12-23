package com.rylanhurley.weddingportal.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.export.ExportService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.search.SearchService;
import com.rylanhurley.weddingportal.task.Task;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import com.rylanhurley.weddingportal.wedding.Wedding;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Controller
@RequestMapping("/planner")
class PlannerController {

	private static final String PEOPLE = "redirect:/planner/weddings/{weddingId}#people";

	private final PlannerService planner;
	private final TaskService tasks;
	private final PrivateNoteService notes;
	private final DocumentService documents;
	private final FileService files;
	private final LinkService links;
	private final PaymentService payments;
	private final SearchService search;
	private final ExportService export;
	private final PortalProperties portal;

	PlannerController(PlannerService planner, TaskService tasks, PrivateNoteService notes, DocumentService documents,
			FileService files, LinkService links, PaymentService payments, SearchService search,
			ExportService export, PortalProperties portal) {
		this.planner = planner;
		this.tasks = tasks;
		this.notes = notes;
		this.documents = documents;
		this.files = files;
		this.links = links;
		this.payments = payments;
		this.search = search;
		this.export = export;
		this.portal = portal;
	}

	@GetMapping
	String weddings(Model model) {
		model.addAttribute("weddings", planner.weddings());
		model.addAttribute("tasks", tasks.open().stream().filter(task -> task.isSoon(portal.today())).toList());
		model.addAttribute("today", portal.today());
		return "planner/weddings";
	}

	@GetMapping("/search")
	String search(@RequestParam(defaultValue = "") @Size(max = 200) String q, Model model) {
		model.addAttribute("q", q);
		model.addAttribute("results", search.find(q));
		return "planner/search";
	}

	@GetMapping("/download")
	void downloadEverything(HttpServletResponse response) throws IOException {
		response.setContentType("application/zip");
		response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
				"attachment; filename=\"weddings-" + portal.today() + ".zip\"");
		export.write(response.getOutputStream());
	}

	@PostMapping("/weddings")
	String create(@RequestParam @NotBlank @Size(max = 120) String name,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate date) {
		return "redirect:/planner/weddings/" + planner.create(name, date).getId();
	}

	@GetMapping("/weddings/{weddingId}")
	String wedding(@PathVariable UUID weddingId, Model model) {
		Wedding wedding = planner.wedding(weddingId);
		model.addAttribute("wedding", wedding);
		model.addAttribute("joinMessage", """
				Hi! I made a private page for your wedding. Open %s/join and type this code: %s

				You can each make your own account, and you'll stay signed in.""".formatted(
				ServletUriComponentsBuilder.fromCurrentContextPath().toUriString(), wedding.getJoinCode()));
		model.addAttribute("people", planner.people(weddingId));
		List<Task> all = tasks.of(weddingId);
		model.addAttribute("tasks", all.stream().filter(task -> task.isSoon(portal.today())).toList());
		model.addAttribute("later", all.stream().filter(task -> task.isForLater(portal.today())).toList());
		model.addAttribute("finished", all.stream().filter(Task::done).toList());
		model.addAttribute("notes", notes.of(weddingId));
		model.addAttribute("documents", documents.of(weddingId));
		model.addAttribute("files", files.of(weddingId));
		model.addAttribute("links", links.of(weddingId));
		model.addAttribute("payments", payments.of(weddingId));
		model.addAttribute("audiences", Audience.values());
		model.addAttribute("today", portal.today());
		return "planner/wedding";
	}

	@PostMapping("/weddings/{weddingId}/details")
	String change(@PathVariable UUID weddingId, @RequestParam @NotBlank @Size(max = 120) String name,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate date,
			@RequestParam(required = false) @Size(max = 200) String place) {
		planner.change(weddingId, name, date, place);
		return "redirect:/planner/weddings/{weddingId}";
	}

	@PostMapping("/weddings/{weddingId}/code")
	String replaceJoinCode(@PathVariable UUID weddingId) {
		planner.replaceJoinCode(weddingId);
		return PEOPLE;
	}

	@PostMapping("/weddings/{weddingId}/let-one-more-in")
	String letOneMoreIn(@PathVariable UUID weddingId) {
		planner.letOneMoreIn(weddingId);
		return PEOPLE;
	}

	@PostMapping("/weddings/{weddingId}/people/{membershipId}/remove")
	String remove(@PathVariable UUID weddingId, @PathVariable UUID membershipId) {
		planner.remove(weddingId, membershipId);
		return PEOPLE;
	}
}
