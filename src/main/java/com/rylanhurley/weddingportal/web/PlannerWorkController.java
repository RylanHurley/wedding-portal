package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;
import java.util.UUID;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.PlannerService;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The planner's work inside one wedding: to-dos, private notes and documents. */
@Controller
@RequestMapping("/planner/weddings/{weddingId}")
class PlannerWorkController {

	private static final String WEDDING = "redirect:/planner/weddings/{weddingId}";
	private static final String DOCUMENT = WEDDING + "/documents/{documentId}";
	private static final int MAX_TEXT = 100_000;

	private final PlannerService planner;
	private final TaskService tasks;
	private final PrivateNoteService notes;
	private final DocumentService documents;

	PlannerWorkController(PlannerService planner, TaskService tasks, PrivateNoteService notes,
			DocumentService documents) {
		this.planner = planner;
		this.tasks = tasks;
		this.notes = notes;
		this.documents = documents;
	}

	@PostMapping("/tasks")
	String addTask(@PathVariable UUID weddingId, @RequestParam @NotBlank @Size(max = 200) String title,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate due,
			@RequestParam(defaultValue = "false") boolean forCouple) {
		planner.wedding(weddingId);
		tasks.add(weddingId, title, due, forCouple);
		return WEDDING;
	}

	@PostMapping("/tasks/{taskId}/done")
	String setTaskDone(@PathVariable UUID weddingId, @PathVariable UUID taskId, @RequestParam boolean done,
			@RequestParam(defaultValue = "false") boolean fromHome) {
		tasks.setDone(weddingId, taskId, done);
		return fromHome ? "redirect:/planner" : WEDDING;
	}

	@PostMapping("/tasks/{taskId}")
	String changeTask(@PathVariable UUID weddingId, @PathVariable UUID taskId,
			@RequestParam @NotBlank @Size(max = 200) String title,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate due,
			@RequestParam(defaultValue = "false") boolean forCouple) {
		tasks.change(weddingId, taskId, title, due, forCouple);
		return WEDDING;
	}

	@PostMapping("/tasks/{taskId}/delete")
	String deleteTask(@PathVariable UUID weddingId, @PathVariable UUID taskId) {
		tasks.delete(weddingId, taskId);
		return WEDDING;
	}

	@PostMapping("/notes")
	String addNote(@PathVariable UUID weddingId, @RequestParam @NotBlank @Size(max = MAX_TEXT) String body) {
		planner.wedding(weddingId);
		notes.add(weddingId, body);
		return WEDDING + "#notes";
	}

	@PostMapping("/notes/{noteId}")
	String changeNote(@PathVariable UUID weddingId, @PathVariable UUID noteId,
			@RequestParam @NotBlank @Size(max = MAX_TEXT) String body) {
		notes.change(weddingId, noteId, body);
		return WEDDING + "#notes";
	}

	@PostMapping("/notes/{noteId}/delete")
	String deleteNote(@PathVariable UUID weddingId, @PathVariable UUID noteId) {
		notes.delete(weddingId, noteId);
		return WEDDING + "#notes";
	}

	@PostMapping("/documents")
	String createDocument(@PathVariable UUID weddingId, @RequestParam @NotBlank @Size(max = 200) String title) {
		planner.wedding(weddingId);
		return WEDDING + "/documents/" + documents.create(weddingId, title);
	}

	@GetMapping("/documents/{documentId}")
	String document(@PathVariable UUID weddingId, @PathVariable UUID documentId, Model model) {
		model.addAttribute("document", documents.get(weddingId, documentId));
		model.addAttribute("wedding", planner.wedding(weddingId));
		model.addAttribute("agreements", documents.agreements(documentId));
		model.addAttribute("audiences", Audience.values());
		return "planner/document";
	}

	@PostMapping("/documents/{documentId}/draft")
	String saveDraft(@PathVariable UUID weddingId, @PathVariable UUID documentId,
			@RequestParam @Size(max = MAX_TEXT) String text, RedirectAttributes flash) {
		documents.saveDraft(weddingId, documentId, text);
		flash.addFlashAttribute("notice", "Draft saved. Only you can see it.");
		return DOCUMENT;
	}

	@PostMapping("/documents/{documentId}/publish")
	String publish(@PathVariable UUID weddingId, @PathVariable UUID documentId,
			@RequestParam @NotBlank @Size(max = MAX_TEXT) String text, RedirectAttributes flash) {
		documents.publish(weddingId, documentId, text);
		flash.addFlashAttribute("notice", "Published.");
		return DOCUMENT;
	}

	@PostMapping("/documents/{documentId}/discard")
	String discardDraft(@PathVariable UUID weddingId, @PathVariable UUID documentId, RedirectAttributes flash) {
		documents.discardDraft(weddingId, documentId);
		flash.addFlashAttribute("notice", "Draft thrown away. This is the published version.");
		return DOCUMENT;
	}

	@PostMapping("/documents/{documentId}/settings")
	String changeSettings(@PathVariable UUID weddingId, @PathVariable UUID documentId,
			@RequestParam @NotBlank @Size(max = 200) String title, @RequestParam Audience audience,
			@RequestParam(defaultValue = "false") boolean needsAgreement, RedirectAttributes flash) {
		documents.changeSettings(weddingId, documentId, title, audience, needsAgreement);
		flash.addFlashAttribute("notice", "Settings saved.");
		return DOCUMENT;
	}

	@PostMapping("/documents/{documentId}/delete")
	String deleteDocument(@PathVariable UUID weddingId, @PathVariable UUID documentId, RedirectAttributes flash) {
		if (documents.delete(weddingId, documentId)) {
			return WEDDING;
		}
		flash.addFlashAttribute("notice",
				"Someone agreed to this, so it can't be deleted. To hide it, set who can see it to \"Only me\".");
		return DOCUMENT;
	}
}
