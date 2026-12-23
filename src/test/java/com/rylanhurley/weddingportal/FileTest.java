package com.rylanhurley.weddingportal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.UUID;

import com.rylanhurley.weddingportal.document.DocumentService;
import com.rylanhurley.weddingportal.file.FileService;
import com.rylanhurley.weddingportal.note.PrivateNoteService;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.search.SearchResult;
import com.rylanhurley.weddingportal.search.SearchService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Uploads, who can open them, and the planner's search. */
class FileTest extends PortalTest {

	private static final byte[] PDF = "%PDF-1.7 seating".getBytes(StandardCharsets.ISO_8859_1);

	@Autowired
	FileService files;
	@Autowired
	SearchService search;
	@Autowired
	PrivateNoteService notes;
	@Autowired
	DocumentService documents;

	UUID wedding;
	PortalUser plannerUser;
	PortalUser sofia;
	PortalUser parent;

	@BeforeEach
	void oneWedding() throws Exception {
		wedding = wedding("Sofia & James");
		plannerUser = signIn("Planner");
		sofia = member("Sofia", wedding, Role.COUPLE);
		parent = member("Maria", wedding, Role.PARENT);
	}

	private ResultActions upload(PortalUser user, String path, String name, byte[] content) throws Exception {
		return mvc.perform(multipart("/planner/weddings/" + wedding + path)
				.file(new MockMultipartFile("file", name, "text/html", content)).with(as(user)).with(csrf()));
	}

	private ResultActions open(PortalUser user, UUID file) throws Exception {
		return mvc.perform(get("/weddings/{w}/files/{f}", wedding, file).with(as(user)));
	}

	@Test
	void anUploadIsOnlyThePlannersUntilShared() throws Exception {
		upload(plannerUser, "/files", "Seating.pdf", PDF).andExpect(status().isFound());
		UUID file = files.of(wedding).getFirst().id();
		open(sofia, file).andExpect(status().isNotFound());
		mvc.perform(get("/weddings/{w}", wedding).with(as(sofia)))
				.andExpect(content().string(not(containsString("Seating.pdf"))));

		mvc.perform(post("/planner/weddings/{w}/files/{f}/share", wedding, file).with(as(plannerUser)).with(csrf())
				.param("audience", "COUPLE"));
		open(sofia, file).andExpect(status().isOk()).andExpect(content().bytes(PDF))
				.andExpect(header().string("Cache-Control", containsString("no-store")));
		open(parent, file).andExpect(status().isNotFound());
	}

	@Test
	void clientsCannotUpload() throws Exception {
		upload(sofia, "/files", "x.pdf", PDF).andExpect(status().isForbidden());
		assertThat(count("shared_file")).isZero();
	}

	@Test
	void aWebPageDressedUpAsAPictureIsOnlyEverDownloaded() throws Exception {
		for (String name : new String[] { "photo.png", "page.html", "drawing.svg" }) {
			UUID file = files.add(wedding, name, "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
			files.share(wedding, file, Audience.EVERYONE);
			open(sofia, file)
					.andExpect(header().string("Content-Type", "application/octet-stream"))
					.andExpect(header().string("Content-Disposition", startsWith("attachment")))
					.andExpect(header().string("X-Content-Type-Options", "nosniff"));
		}
	}

	@Test
	void picturesAndPdfsOpenInTheBrowser() throws Exception {
		byte[] png = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0 };
		byte[] jpeg = { (byte) 0xff, (byte) 0xd8, (byte) 0xff, 0 };
		byte[][] contents = { PDF, png, jpeg };
		String[] types = { "application/pdf", "image/png", "image/jpeg" };
		for (int i = 0; i < types.length; i++) {
			UUID file = files.add(wedding, "file", contents[i]);
			files.share(wedding, file, Audience.EVERYONE);
			open(parent, file).andExpect(header().string("Content-Type", types[i]))
					.andExpect(header().string("Content-Disposition", startsWith("inline")));
		}
	}

	@Test
	void replacingKeepsThePlaceAndWhoCanSeeIt() throws Exception {
		UUID file = files.add(wedding, "v1.pdf", PDF);
		files.share(wedding, file, Audience.COUPLE);
		upload(plannerUser, "/files/" + file + "/replace", "v2.pdf", "%PDF-1.7 new".getBytes(StandardCharsets.UTF_8));
		open(sofia, file).andExpect(content().string("%PDF-1.7 new"))
				.andExpect(header().string("Content-Disposition", containsString("v2.pdf")));
	}

	@Test
	void bigFilesArriveWholeAndNeverHalfOfTwoVersions() throws Exception {
		byte[] big = new byte[3_000_001];
		new Random(1).nextBytes(big);
		UUID file = files.add(wedding, "big.zip", big);
		files.share(wedding, file, Audience.COUPLE);
		open(sofia, file).andExpect(content().bytes(big)).andExpect(header().longValue("Content-Length", big.length));

		try (var reading = files.content(wedding, files.get(wedding, file))) {
			assertThat(reading.readNBytes(1000)).isEqualTo(Arrays.copyOf(big, 1000));
			files.replace(wedding, file, "big.zip", new byte[3_000_001]);
			assertThatThrownBy(reading::readAllBytes).isInstanceOf(IOException.class);
		}
	}

	@Test
	void emptyAndHugeFilesAreRefusedWithAReason() throws Exception {
		upload(plannerUser, "/files", "empty.pdf", new byte[0]).andExpect(flash().attributeExists("fileProblem"));
		upload(plannerUser, "/files", "huge.pdf", new byte[(int) FileService.MAX_BYTES + 1])
				.andExpect(flash().attribute("fileProblem", containsString("25 MB")));
		assertThat(count("shared_file")).isZero();
	}

	@Test
	void filesCannotBeTouchedThroughADifferentWedding() throws Exception {
		UUID file = files.add(wedding, "Seating.pdf", PDF);
		String wrong = "/planner/weddings/" + wedding("Priya & Dan") + "/files/" + file;
		mvc.perform(get(wrong).with(as(plannerUser))).andExpect(status().isNotFound());
		mvc.perform(post(wrong + "/share").with(as(plannerUser)).with(csrf()).param("audience", "EVERYONE"))
				.andExpect(status().isNotFound());
		mvc.perform(post(wrong + "/delete").with(as(plannerUser)).with(csrf())).andExpect(status().isNotFound());
		mvc.perform(multipart(wrong + "/replace").file(new MockMultipartFile("file", "x", null, PDF))
				.with(as(plannerUser)).with(csrf())).andExpect(status().isNotFound());
		assertThat(files.get(wedding, file).audience()).isEqualTo(Audience.PLANNER);
	}

	@Test
	void namesAreCleanedUp() {
		assertThat(files.get(wedding, files.add(wedding, "C:\\me\\Mood board.png", PDF)).name())
				.isEqualTo("Mood board.png");
		assertThat(files.get(wedding, files.add(wedding, "bad\r\nname.pdf", PDF)).name()).isEqualTo("badname.pdf");
		assertThat(files.get(wedding, files.add(wedding, "", PDF)).name()).isEqualTo("File");
	}

	@Test
	void searchFindsEverythingAcrossWeddings() throws Exception {
		UUID other = wedding("Priya & Dan");
		files.add(wedding, "Florist quote.pdf", PDF);
		notes.add(other, "Call the FLORIST back");
		UUID document = documents.create(other, "Vendors");
		documents.publish(other, document, "Florist: Fern & Field");
		assertThat(search.find(" florist ")).extracting(SearchResult::kind)
				.containsExactlyInAnyOrder("File", "Private note", "Document");
		assertThat(search.find("priya")).extracting(SearchResult::kind).containsExactly("Wedding");
		assertThat(search.find("100%_")).isEmpty();
		assertThat(search.find("  ")).isEmpty();
		mvc.perform(get("/planner/search").param("q", "florist").with(as(plannerUser)))
				.andExpect(content().string(containsString("Florist quote.pdf")));
		mvc.perform(get("/planner/search").param("q", "florist").with(as(sofia))).andExpect(status().isForbidden());
	}
}
