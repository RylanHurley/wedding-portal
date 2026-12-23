package com.rylanhurley.weddingportal.web;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.web.CouplePages.Viewer;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.Membership;
import com.rylanhurley.weddingportal.wedding.Wedding;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class ClientController {

	private final MemberService members;
	private final TaskService tasks;
	private final DocumentService documents;
	private final CouplePages pages;

	ClientController(MemberService members, TaskService tasks, DocumentService documents, CouplePages pages) {
		this.members = members;
		this.tasks = tasks;
		this.documents = documents;
		this.pages = pages;
	}

	@GetMapping("/weddings")
	String weddings(@AuthenticationPrincipal PortalUser user, Model model) {
		List<Membership> all = members.memberships(user.personId());
		if (all.isEmpty()) {
			return "redirect:/join";
		}
		if (all.size() == 1) {
			return "redirect:/weddings/" + all.getFirst().getWedding().getId();
		}
		model.addAttribute("weddings", all.stream().map(Membership::getWedding).toList());
		return "client/weddings";
	}

	@GetMapping("/weddings/{weddingId}")
	String wedding(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId, Model model) {
		return pages.wedding(theirs(user, weddingId), Viewer.member(user.personId(), weddingId), model);
	}

	@GetMapping("/weddings/{weddingId}/calendar")
	String calendar(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId,
			@RequestParam(required = false) YearMonth month, Model model) {
		return pages.calendar(theirs(user, weddingId), month, Viewer.member(user.personId(), weddingId), model);
	}

	@PostMapping("/weddings/{weddingId}/tasks/{taskId}/done")
	String setTaskDone(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId,
			@PathVariable UUID taskId, @RequestParam boolean done) {
		members.requireMember(user.personId(), weddingId);
		tasks.setDoneByCouple(weddingId, taskId, done);
		return "redirect:/weddings/{weddingId}";
	}

	@GetMapping("/weddings/{weddingId}/documents/{documentId}")
	String document(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId,
			@PathVariable UUID documentId, Model model) {
		return pages.document(theirs(user, weddingId), documentId, Viewer.member(user.personId(), weddingId), model);
	}

	@PostMapping("/weddings/{weddingId}/documents/{documentId}/agree")
	String agree(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId, @PathVariable UUID documentId,
			@RequestParam int version, @RequestParam @NotBlank @Size(max = 200) String name, RedirectAttributes flash) {
		members.requireMember(user.personId(), weddingId);
		if (!documents.agree(weddingId, documentId, version, user.personId(), name)) {
			flash.addFlashAttribute("notice", "Your planner just updated this. Please read the new version first.");
		}
		return "redirect:/weddings/{weddingId}/documents/{documentId}";
	}

	private Wedding theirs(PortalUser user, UUID weddingId) {
		return members.requireMember(user.personId(), weddingId).getWedding();
	}
}
