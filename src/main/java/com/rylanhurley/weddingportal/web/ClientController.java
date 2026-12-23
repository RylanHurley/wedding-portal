package com.rylanhurley.weddingportal.web;

import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.document.Document;
import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.MemberService.JoinResult;
import com.rylanhurley.weddingportal.wedding.Membership;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import com.rylanhurley.weddingportal.wedding.Role;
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
	private final FileService files;
	private final PortalProperties portal;

	ClientController(MemberService members, TaskService tasks, DocumentService documents, FileService files,
			PortalProperties portal) {
		this.members = members;
		this.tasks = tasks;
		this.documents = documents;
		this.files = files;
		this.portal = portal;
	}

	@GetMapping("/weddings")
	String weddings(@AuthenticationPrincipal PortalUser user, Model model) {
		List<Membership> all = members.memberships(user.personId());
		if (all.isEmpty()) {
			return "redirect:/join";
		}
		model.addAttribute("weddings", all.stream().filter(m -> !m.isWaiting()).map(Membership::getWedding).toList());
		model.addAttribute("waiting", all.stream().anyMatch(Membership::isWaiting));
		return "client/weddings";
	}

	@GetMapping("/weddings/{weddingId}")
	String wedding(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId, Model model) {
		Membership membership = members.requireMember(user.personId(), weddingId);
		model.addAttribute("wedding", membership.getWedding());
		model.addAttribute("role", membership.getRole());
		model.addAttribute("documents", documents.visibleTo(membership.getRole(), weddingId));
		model.addAttribute("files", files.visibleTo(membership.getRole(), weddingId));
		model.addAttribute("tasks", membership.getRole() == Role.COUPLE ? tasks.forCouple(weddingId) : List.of());
		model.addAttribute("today", portal.today());
		return "client/wedding";
	}

	@PostMapping("/weddings/{weddingId}/tasks/{taskId}/done")
	String setTaskDone(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId,
			@PathVariable UUID taskId, @RequestParam boolean done) {
		if (members.requireMember(user.personId(), weddingId).getRole() != Role.COUPLE) {
			throw new NotFoundException();
		}
		tasks.setDoneByCouple(weddingId, taskId, done);
		return "redirect:/weddings/{weddingId}";
	}

	@GetMapping("/weddings/{weddingId}/documents/{documentId}")
	String document(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId,
			@PathVariable UUID documentId, Model model) {
		Membership membership = members.requireMember(user.personId(), weddingId);
		Document document = documents.visibleTo(membership.getRole(), weddingId, documentId);
		model.addAttribute("wedding", membership.getWedding());
		model.addAttribute("document", document);
		model.addAttribute("canAgree", document.needsAgreement() && membership.getRole() == Role.COUPLE);
		model.addAttribute("agreement", documents.agreements(documentId).stream()
				.filter(a -> a.personId().equals(user.personId()) && a.number() == document.version())
				.findFirst().orElse(null));
		return "client/document";
	}

	@PostMapping("/weddings/{weddingId}/documents/{documentId}/agree")
	String agree(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId, @PathVariable UUID documentId,
			@RequestParam int version, @RequestParam @NotBlank @Size(max = 200) String name, RedirectAttributes flash) {
		Role role = members.requireMember(user.personId(), weddingId).getRole();
		if (!documents.agree(role, weddingId, documentId, version, user.personId(), name)) {
			flash.addFlashAttribute("notice", "Your planner just updated this. Please read the new version first.");
		}
		return "redirect:/weddings/{weddingId}/documents/{documentId}";
	}

	@GetMapping("/join")
	String joinForm() {
		return "client/join";
	}

	@PostMapping("/join")
	String join(@AuthenticationPrincipal PortalUser user, @RequestParam String code, Model model) {
		JoinResult result = members.join(user.personId(), code);
		if (result == JoinResult.JOINED) {
			return "redirect:/weddings";
		}
		model.addAttribute("problem", result);
		return "client/join";
	}
}
