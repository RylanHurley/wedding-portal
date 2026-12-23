package com.rylanhurley.weddingportal;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import com.rylanhurley.weddingportal.person.PortalUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The public website, and the page where the planner writes it. */
class SiteTest extends PortalTest {

	PortalUser boss;

	@BeforeEach
	@AfterEach
	void blankWebsite() {
		jdbc.sql("""
				update site set name = 'Wedding Portal', tagline = '', about = '', email = '', phone = '',
					instagram = '', facebook = '', tiktok = '', photo = null, photo_version = ''
				""").update();
		boss = signIn("Planner");
	}

	private ResultActions save(String... changes) throws Exception {
		var request = post("/planner/website").with(as(boss)).with(csrf());
		var values = new java.util.HashMap<>(Map.of("name", "Juniper & Vale", "tagline", "", "about", "", "email", "",
				"phone", "", "instagram", "", "facebook", "", "tiktok", ""));
		for (int i = 0; i < changes.length; i += 2) {
			values.put(changes[i], changes[i + 1]);
		}
		values.forEach(request::param);
		return mvc.perform(request);
	}

	private String website() throws Exception {
		return mvc.perform(get("/")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private ResultActions upload(byte[] photo) throws Exception {
		return mvc.perform(multipart("/planner/website/photo").file(new MockMultipartFile("photo", photo))
				.with(as(boss)).with(csrf()));
	}

	private BufferedImage photo() throws Exception {
		return ImageIO.read(new ByteArrayInputStream(
				mvc.perform(get("/photo")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()));
	}

	@Test
	void whatThePlannerWritesIsWhatEveryoneSees() throws Exception {
		save("tagline", "Weddings and private events", "about", "First line.\n\nSecond line.", "email",
				"hello@example.com", "phone", "(555) 010-0199", "instagram", "@juniper.vale", "facebook", "junipervale",
				"tiktok", "junipervale").andExpect(redirectedUrl("/planner/website"));
		assertThat(website()).contains("<title>Juniper &amp; Vale | Weddings and private events</title>",
				"First line.\n\nSecond line.", "mailto:hello@example.com", "tel:5550100199",
				"https://www.instagram.com/juniper.vale", "https://www.facebook.com/junipervale",
				"https://www.tiktok.com/@junipervale", ">Login<", "property=\"og:title\" content=\"Juniper &amp; Vale\"");
	}

	@Test
	void emptyBoxesLeaveNothingBehind() throws Exception {
		save().andExpect(redirectedUrl("/planner/website"));
		assertThat(website()).contains("<title>Juniper &amp; Vale</title>", ">Login<")
				.doesNotContain("About", "Contact", "Instagram", "Facebook", "TikTok", "mailto:", "<main", "<img");
	}

	@Test
	void theBusinessNameIsOnEveryPageAndInTheEmails() throws Exception {
		save();
		var sofia = signIn("Sofia");
		var wedding = wedding("Sofia & James");
		join(sofia, wedding);
		mvc.perform(get("/weddings/" + wedding).with(as(sofia))).andExpect(content().string(containsString("Juniper &amp; Vale</a>")));
		mvc.perform(get("/planner").with(as(boss))).andExpect(content().string(containsString("Juniper &amp; Vale</a>")));
		mvc.perform(get("/join")).andExpect(content().string(containsString("Juniper &amp; Vale</a>")));
		mvc.perform(post("/login/email").with(csrf()).param("email", "sofia@example.com"));
		assertThat(INTERNET.waitForMail(1).text()).contains("Juniper & Vale");
	}

	@Test
	void whateverSheTypesStaysText() throws Exception {
		save("name", "<script>alert(1)</script>", "about", "</p><img src=x onerror=alert(1)>", "tagline", "\"><b>",
				"phone", "\" onclick=\"x");
		assertThat(website()).doesNotContain("<script", "<img", "<b>", "onclick=\"x");
	}

	@Test
	void onlyThePlannerCanChangeIt() throws Exception {
		var sofia = signIn("Sofia");
		join(sofia, wedding("Sofia & James"));
		for (String page : List.of("/planner/website", "/planner/website/photo", "/planner/website/photo/remove")) {
			mvc.perform(post(page).with(as(sofia)).with(csrf()).param("name", "Hacked")).andExpect(status().isForbidden());
			mvc.perform(post(page).with(csrf()).param("name", "Hacked")).andExpect(status().is3xxRedirection());
		}
		assertThat(website()).contains("Wedding Portal").doesNotContain("Hacked");
	}

	@ParameterizedTest
	@CsvSource({
			"instagram, https://www.instagram.com/example?igsh=abc123, https://www.instagram.com/example",
			"instagram, instagram.com/example/, https://instagram.com/example/",
			"tiktok, @some.one_1, https://www.tiktok.com/@some.one_1",
			"tiktok, https://vm.tiktok.com/ZM123/, https://vm.tiktok.com/ZM123/",
			"facebook, http://m.facebook.com/example, https://m.facebook.com/example",
			"facebook, https://www.facebook.com/profile.php?id=100, https://www.facebook.com/profile.php?id=100",
			"facebook, https://www.facebook.com/profile.php, https://www.facebook.com/profile.php" })
	void aNameOrACopiedLinkBothWork(String box, String typed, String link) throws Exception {
		save(box, typed).andExpect(redirectedUrl("/planner/website"));
		assertThat(website()).contains("href=\"" + link + "\"");
	}

	@ParameterizedTest
	@ValueSource(strings = { "javascript:alert(1)", "https://evil.example.com/instagram.com", "https://instagram.com",
			"https://instagram.com.evil.example/x", "https://notinstagram.com/x", "https://instagram.com@evil.example/x",
			"https://instagram.com:8443/x", "my page", "data:text/html,x", "https://instagram.com/a b", "//evil.example/x" })
	void aLinkToAnywhereElseIsNotSavedAndNothingSheTypedIsLost(String typed) throws Exception {
		save("instagram", typed, "about", "A long story she just wrote").andExpect(status().isOk())
				.andExpect(content().string(containsString("Not saved yet. Check Instagram")))
				.andExpect(content().string(containsString("A long story she just wrote")));
		assertThat(website()).contains("Wedding Portal").doesNotContain("A long story");
	}

	@Test
	void aPhonePhotoComesOutSmallTheRightWayUpAndWithoutItsLocation() throws Exception {
		// 3000 wide as stored, red on the left, with the note "turn me a quarter to the right" and a place in it.
		BufferedImage stored = new BufferedImage(3000, 2000, BufferedImage.TYPE_INT_RGB);
		var brush = stored.createGraphics();
		brush.setColor(Color.RED);
		brush.fillRect(0, 0, 1500, 2000);
		brush.setColor(Color.BLUE);
		brush.fillRect(1500, 0, 1500, 2000);
		byte[] original = withPhoneNotes(encode(stored, "jpeg"), 6, "GPS 41.5N 90.5W");
		assertThat(new String(original, StandardCharsets.ISO_8859_1)).contains("GPS 41.5N");

		upload(original).andExpect(flash().attributeExists("notice"));
		BufferedImage shown = photo();
		assertThat(shown.getHeight()).isBetween(1400, 1600);
		assertThat((double) shown.getHeight() / shown.getWidth()).isBetween(1.49, 1.51);
		assertThat(new Color(shown.getRGB(shown.getWidth() / 2, 100)).getRed()).isGreaterThan(230);
		assertThat(new Color(shown.getRGB(shown.getWidth() / 2, shown.getHeight() - 100)).getBlue()).isGreaterThan(230);
		String saved = new String(jdbc.sql("select photo from site").query(byte[].class).single(), StandardCharsets.ISO_8859_1);
		assertThat(saved).doesNotContain("GPS", "Exif");
	}

	/** A corner that starts top left must land where a viewer that follows the note would put it. */
	@ParameterizedTest
	@CsvSource({ "1, false, false, 300", "2, true, false, 300", "3, true, true, 300", "4, false, true, 300",
			"5, false, false, 200", "6, true, false, 200", "7, true, true, 200", "8, false, true, 200" })
	void everyWayAPhoneCanBeHeld(int turn, boolean right, boolean bottom, int width) throws Exception {
		BufferedImage stored = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
		var brush = stored.createGraphics();
		brush.setColor(Color.WHITE);
		brush.fillRect(0, 0, 60, 60);
		upload(withPhoneNotes(encode(stored, "jpeg"), turn, "x"));
		BufferedImage shown = photo();
		assertThat(shown.getWidth()).isEqualTo(width);
		int x = right ? shown.getWidth() - 20 : 20;
		int y = bottom ? shown.getHeight() - 20 : 20;
		assertThat(new Color(shown.getRGB(x, y)).getRed()).isGreaterThan(200);
	}

	@Test
	void aSeeThroughPngGetsAWhiteBackground() throws Exception {
		upload(encode(new BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB), "png"));
		assertThat(new Color(photo().getRGB(25, 25)).getGreen()).isGreaterThan(250);
	}

	@Test
	void aFileThatIsNotAPhotoChangesNothing() throws Exception {
		upload(encode(new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB), "png"));
		String before = jdbc.sql("select photo_version from site").query(String.class).single();
		List<byte[]> bad = new ArrayList<>(List.of(new byte[0], "<html><script>".getBytes(), "%PDF-1.7".getBytes()));
		byte[] real = encode(new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB), "png");
		bad.add(java.util.Arrays.copyOf(real, 40));
		byte[] huge = real.clone();
		huge[16] = 0x7f; // claims to be two billion pixels wide
		bad.add(huge);
		for (byte[] file : bad) {
			upload(file).andExpect(flash().attributeExists("photoProblem"));
		}
		assertThat(jdbc.sql("select photo_version from site").query(String.class).single()).isEqualTo(before);
	}

	@Test
	void aPhotoCanBeTakenDown() throws Exception {
		mvc.perform(get("/photo")).andExpect(status().isNotFound());
		upload(encode(new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB), "png"));
		mvc.perform(get("/photo")).andExpect(header().string("Cache-Control", "max-age=31536000, public"))
				.andExpect(content().contentType("image/jpeg"));
		assertThat(website()).contains("<img", "og:image\" content=\"http://localhost/photo?v=");
		mvc.perform(post("/planner/website/photo/remove").with(as(boss)).with(csrf()));
		assertThat(website()).doesNotContain("<img");
		mvc.perform(get("/photo")).andExpect(status().isNotFound());
	}

	private static byte[] encode(BufferedImage image, String format) throws IOException {
		var bytes = new ByteArrayOutputStream();
		ImageIO.write(image, format, bytes);
		return bytes.toByteArray();
	}

	/** Puts an Exif part right after the start of the JPEG, the way phones do: which way to turn it, and some text. */
	private static byte[] withPhoneNotes(byte[] jpeg, int turn, String text) throws IOException {
		var notes = new ByteArrayOutputStream();
		notes.write("Exif\0\0MM\0*\0\0\0\10\0\1\1\22\0\3\0\0\0\1\0".getBytes(StandardCharsets.ISO_8859_1));
		notes.write(turn);
		notes.write(new byte[6]);
		notes.write(text.getBytes(StandardCharsets.ISO_8859_1));
		var file = new ByteArrayOutputStream();
		file.write(jpeg, 0, 2);
		file.write(new byte[] { (byte) 0xff, (byte) 0xe1, (byte) (notes.size() + 2 >> 8), (byte) (notes.size() + 2) });
		file.write(notes.toByteArray());
		file.write(jpeg, 2, jpeg.length - 2);
		return file.toByteArray();
	}
}
