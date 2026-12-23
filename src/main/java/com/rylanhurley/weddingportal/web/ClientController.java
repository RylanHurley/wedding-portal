package com.rylanhurley.weddingportal.web;

import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.document.Document;
import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.file.SharedFile;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.Task;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.MemberService.JoinResult;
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
	private final FileService files;
	private final LinkService links;
	private final PaymentService payments;
	private final PortalProperties portal;

	ClientController(MemberService members, TaskService tasks, DocumentService documents, FileService files,
			LinkService links, PaymentService payments, PortalProperties portal) {
		this.members = members;
		this.tasks = tasks;
		this.documents = documents;
		this.files = files;
		this.links = links;
		this.payments = payments;
		this.portal = portal;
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
		Wedding wedding = members.requireMember(user.personId(), weddingId).getWedding();
		List<Task> todo = tasks.forCouple(weddingId);
		List<Document> shared = documents.forCouple(weddingId);
		List<SharedFile> sharedFiles = files.forCouple(weddingId);
		model.addAttribute("wedding", wedding);
		model.addAttribute("invitation", Invitation.of(wedding, portal.today()));
		model.addAttribute("tasks", todo.stream().filter(task -> !task.done()).toList());
		model.addAttribute("finished", todo.stream().filter(Task::done).toList());
		model.addAttribute("documents", shared);
		model.addAttribute("toAgree", shared.stream().filter(Document::needsAgreement)
				.filter(document -> documents.agreement(document, user.personId()).isEmpty()).toList());
		model.addAttribute("pictures", sharedFiles.stream().filter(SharedFile::isImage).toList());
		model.addAttribute("files", sharedFiles.stream().filter(file -> !file.isImage()).toList());
		model.addAttribute("links", links.forCouple(weddingId));
		model.addAttribute("payments", payments.of(weddingId));
		model.addAttribute("today", portal.today());
		return "client/wedding";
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
		Membership membership = members.requireMember(user.personId(), weddingId);
		Document document = documents.forCouple(weddingId, documentId);
		model.addAttribute("wedding", membership.getWedding());
		model.addAttribute("document", document);
		model.addAttribute("canAgree", document.needsAgreement());
		model.addAttribute("agreement", documents.agreement(document, user.personId()).orElse(null));
		return "client/document";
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
