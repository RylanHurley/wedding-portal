package com.rylanhurley.weddingportal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.task.TaskService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExportTest extends PortalTest {

	@Autowired
	TaskService tasks;
	@Autowired
	PrivateNoteService notes;
	@Autowired
	DocumentService documents;
	@Autowired
	FileService files;
	@Autowired
	LinkService links;
	@Autowired
	PaymentService payments;

	private Map<String, String> download() throws Exception {
		byte[] zip = mvc.perform(get("/planner/download").with(as(signIn("Planner")))).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsByteArray();
		Map<String, String> contents = new LinkedHashMap<>();
		try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
			for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
				contents.put(entry.getName(), read(in));
			}
		}
		return contents;
	}

	private static String read(ZipInputStream in) throws IOException {
		return new String(in.readAllBytes(), StandardCharsets.UTF_8);
	}

	@Test
	void holdsEverythingThePlannerHas() throws Exception {
		UUID wedding = wedding("Sofia & James");
		PortalUser sofia = member("Sofia", wedding, Role.COUPLE);
		tasks.add(wedding, "Book the florist", null, false);
		notes.add(wedding, "Ask about a tent");
		payments.add(wedding, "Deposit", new BigDecimal("500"), null);
		links.add(wedding, "Board", "https://www.canva.com/a", Audience.COUPLE);
		files.add(wedding, "Seating.pdf", "seats".getBytes(StandardCharsets.UTF_8));
		UUID terms = documents.create(wedding, "Terms");
		documents.changeSettings(wedding, terms, "Terms", Audience.COUPLE, true);
		documents.publish(wedding, terms, "The terms");
		documents.agree(Role.COUPLE, wedding, terms, 1, sofia.personId(), "Sofia Reyes");
		documents.saveDraft(wedding, terms, "Better terms");

		Map<String, String> zip = download();
		assertThat(zip.get("Sofia & James/Wedding.txt")).contains("sofia@example.com", "Book the florist",
				"Ask about a tent", "Deposit, $500.00", "https://www.canva.com/a");
		assertThat(zip.get("Sofia & James/Documents/Terms.txt")).contains("The terms",
				"Agreed to version 1 by Sofia Reyes");
		assertThat(zip).containsEntry("Sofia & James/Documents/Terms (draft).txt", "Better terms")
				.containsEntry("Sofia & James/Files/Seating.pdf", "seats").hasSize(4);
	}

	@Test
	void sameNamesDoNotOverwriteAndOddNamesStayInTheirFolder() throws Exception {
		UUID odd = wedding("../../Sofia: \"J\"");
		wedding("Priya & Dan");
		wedding("priya & dan");
		files.add(odd, "a.pdf", new byte[] { 'x' });
		files.add(odd, "A.pdf", new byte[] { 'y' });
		documents.saveDraft(odd, documents.create(odd, "..\\x"), "hi");
		Map<String, String> zip = download();
		assertThat(zip).hasSize(6);
		assertThat(zip.keySet()).noneMatch(name -> name.contains("..") || name.contains("\\") || name.startsWith("/"))
				.filteredOn(name -> name.toLowerCase().startsWith("priya & dan")).hasSize(2);
	}

	@Test
	void anyoneCanAskIfTheSiteIsUp() throws Exception {
		mvc.perform(get("/health")).andExpect(status().isOk()).andExpect(content().string("ok"));
	}
}
