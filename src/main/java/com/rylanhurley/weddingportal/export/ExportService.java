package com.rylanhurley.weddingportal.export;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.rylanhurley.weddingportal.document.Agreement;
import com.rylanhurley.weddingportal.document.Document;
import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.file.SharedFile;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import com.rylanhurley.weddingportal.wedding.Wedding;
import org.springframework.stereotype.Service;

/** Everything the planner has, as ordinary files in one zip. She can leave with her work at any time. */
@Service
public class ExportService {

	private final PlannerService planner;
	private final TaskService tasks;
	private final PrivateNoteService notes;
	private final DocumentService documents;
	private final FileService files;
	private final LinkService links;
	private final PaymentService payments;

	ExportService(PlannerService planner, TaskService tasks, PrivateNoteService notes, DocumentService documents,
			FileService files, LinkService links, PaymentService payments) {
		this.planner = planner;
		this.tasks = tasks;
		this.notes = notes;
		this.documents = documents;
		this.files = files;
		this.links = links;
		this.payments = payments;
	}

	/** Written out as it goes, so its size doesn't matter to the server's memory. */
	public void write(OutputStream out) throws IOException {
		Set<String> used = new HashSet<>();
		try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
			for (var summary : planner.weddings()) {
				Wedding wedding = planner.wedding(summary.id());
				UUID id = wedding.getId();
				String folder = unused(used, "", wedding.getName()) + "/";
				add(zip, unused(used, folder, "Wedding.txt"), text(overview(wedding)));
				for (Document document : documents.of(id)) {
					if (document.isPublished()) {
						add(zip, unused(used, folder + "Documents/", document.title() + ".txt"),
								text(document.body() + agreements(document)));
					}
					if (document.hasDraft()) {
						add(zip, unused(used, folder + "Documents/", document.title() + " (draft).txt"),
								text(document.draft()));
					}
				}
				for (SharedFile file : files.of(id)) {
					add(zip, unused(used, folder + "Files/", file.name()), files.content(id, file));
				}
			}
		}
	}

	private String overview(Wedding wedding) {
		UUID id = wedding.getId();
		StringBuilder text = new StringBuilder(wedding.getName()).append('\n');
		text.append("Date: ").append(wedding.getWeddingDate() == null ? "not set" : wedding.getWeddingDate()).append('\n');
		text.append("Place: ").append(wedding.getPlace() == null ? "not set" : wedding.getPlace()).append('\n');
		text.append("\nPeople\n");
		planner.people(id).forEach(member -> text.append("- %s, %s, %s%n".formatted(member.getPerson().getName(),
				member.getPerson().getEmail(), member.isWaiting() ? "waiting" : member.getRole().getLabel())));
		text.append("\nTo do\n");
		tasks.of(id).forEach(task -> text.append("- [%s] %s%s (%s)%n".formatted(task.done() ? "x" : " ", task.title(),
				task.dueDate() == null ? "" : ", due " + task.dueDate(), task.forCouple() ? "couple" : "planner")));
		text.append("\nPayments\n");
		payments.of(id).forEach(payment -> text.append("- %s, $%s%s, %s%n".formatted(payment.title(), payment.amount(),
				payment.dueDate() == null ? "" : ", due " + payment.dueDate(),
				payment.isReceived() ? "received " + payment.receivedOn() : "not received")));
		text.append("\nLinks\n");
		links.of(id).forEach(link -> text.append("- %s: %s%n".formatted(link.title(), link.url())));
		text.append("\nPrivate notes\n");
		notes.of(id).forEach(note -> text.append("- ").append(note.body()).append('\n'));
		return text.toString();
	}

	private String agreements(Document document) {
		StringBuilder text = new StringBuilder();
		for (Agreement agreement : documents.agreements(document.id())) {
			text.append("%n%nAgreed to version %d by %s (%s) on %s".formatted(agreement.number(), agreement.typedName(),
					agreement.email(), agreement.agreedAt().toLocalDate()));
		}
		return text.toString();
	}

	private static InputStream text(String text) {
		String windows = text.replace("\r\n", "\n").replace("\n", "\r\n");
		return new ByteArrayInputStream(windows.getBytes(StandardCharsets.UTF_8));
	}

	private static void add(ZipOutputStream zip, String path, InputStream content) throws IOException {
		zip.putNextEntry(new ZipEntry(path));
		content.transferTo(zip);
		zip.closeEntry();
	}

	/** Names come from people, so take out anything a computer could read as a folder or refuse to save. */
	private static String unused(Set<String> used, String folder, String name) {
		String clean = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("\\.{2,}", ".")
				.replaceAll("^[. ]+|[. ]+$", "");
		if (clean.isEmpty()) {
			clean = "Untitled";
		}
		int dot = clean.lastIndexOf('.');
		String start = dot > 0 ? clean.substring(0, dot) : clean;
		String end = dot > 0 ? clean.substring(dot) : "";
		String path = folder + clean;
		for (int i = 2; !used.add(path.toLowerCase(Locale.ROOT)); i++) {
			path = folder + start + " " + i + end;
		}
		return path;
	}
}
