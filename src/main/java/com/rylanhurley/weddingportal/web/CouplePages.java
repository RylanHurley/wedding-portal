package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.document.Document;
import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.file.SharedFile;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.task.Task;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Wedding;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/**
 * Builds the pages a couple sees. The planner's preview goes through here too, so it can't show her anything different
 * from what they get. Whoever calls this has already checked that the person may see this wedding.
 */
@Component
class CouplePages {

	private final TaskService tasks;
	private final DocumentService documents;
	private final FileService files;
	private final LinkService links;
	private final PaymentService payments;
	private final PortalProperties portal;

	CouplePages(TaskService tasks, DocumentService documents, FileService files, LinkService links,
			PaymentService payments, PortalProperties portal) {
		this.tasks = tasks;
		this.documents = documents;
		this.files = files;
		this.links = links;
		this.payments = payments;
		this.portal = portal;
	}

	/** Which person is looking, and the address their pages start with. In a preview nothing can be clicked done. */
	record Viewer(UUID personId, String base, boolean preview) {

		static Viewer member(UUID personId, UUID weddingId) {
			return new Viewer(personId, "/weddings/" + weddingId, false);
		}

		static Viewer planner(UUID previewedPerson, UUID weddingId) {
			return new Viewer(previewedPerson, "/planner/weddings/" + weddingId + "/preview", true);
		}
	}

	String wedding(Wedding wedding, Viewer viewer, Model model) {
		UUID id = wedding.getId();
		LocalDate today = portal.today();
		List<Task> todo = tasks.forCouple(id);
		List<Document> shared = documents.forCouple(id);
		List<SharedFile> sharedFiles = files.forCouple(id);
		add(wedding, viewer, model);
		model.addAttribute("invitation", Invitation.of(wedding, today));
		model.addAttribute("tasks", todo.stream().filter(task -> task.isSoon(today)).toList());
		model.addAttribute("later", todo.stream().filter(task -> task.isForLater(today)).toList());
		model.addAttribute("finished", todo.stream().filter(Task::done).toList());
		model.addAttribute("documents", shared);
		model.addAttribute("toAgree", shared.stream().filter(Document::needsAgreement)
				.filter(document -> documents.agreement(document, viewer.personId()).isEmpty()).toList());
		model.addAttribute("pictures", sharedFiles.stream().filter(SharedFile::isImage).toList());
		model.addAttribute("files", sharedFiles.stream().filter(file -> !file.isImage()).toList());
		model.addAttribute("links", links.forCouple(id));
		model.addAttribute("payments", payments.of(id));
		return "client/wedding";
	}

	String document(Wedding wedding, UUID documentId, Viewer viewer, Model model) {
		Document document = documents.forCouple(wedding.getId(), documentId);
		add(wedding, viewer, model);
		model.addAttribute("document", document);
		model.addAttribute("canAgree", document.needsAgreement());
		model.addAttribute("agreement", documents.agreement(document, viewer.personId()).orElse(null));
		return "client/document";
	}

	String calendar(Wedding wedding, YearMonth month, Viewer viewer, Model model) {
		LocalDate today = portal.today();
		Map<LocalDate, List<String>> day = wedding.getWeddingDate() == null ? Map.of()
				: Map.of(wedding.getWeddingDate(), List.of("Your wedding"));
		add(wedding, viewer, model);
		model.addAttribute("page", MonthPage.of(MonthPage.pick(month, today), today, tasks.forCouple(wedding.getId()),
				day, viewer.base() + "/calendar"));
		return "client/calendar";
	}

	private void add(Wedding wedding, Viewer viewer, Model model) {
		model.addAttribute("wedding", wedding);
		model.addAttribute("base", viewer.base());
		model.addAttribute("preview", viewer.preview());
		model.addAttribute("today", portal.today());
	}
}
