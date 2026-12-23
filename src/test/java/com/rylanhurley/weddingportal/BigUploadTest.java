package com.rylanhurley.weddingportal;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Version;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

/** Needs a real server, because the server itself turns these uploads away before the app sees them. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class BigUploadTest extends PortalTest {

	@LocalServerPort
	int port;

	@Test
	void aHugeUploadGetsAClearPageNotABrokenConnection() throws Exception {
		byte[] start = "--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.zip\"\r\n\r\n"
				.getBytes(StandardCharsets.UTF_8);
		byte[] end = "\r\n--x--\r\n".getBytes(StandardCharsets.UTF_8);
		var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/planner/weddings"))
				.header("Content-Type", "multipart/form-data; boundary=x").header("Accept", "text/html")
				.POST(BodyPublishers.ofByteArrays(List.of(start, new byte[70 * 1024 * 1024], end))).build();
		try (var browser = HttpClient.newBuilder().version(Version.HTTP_1_1).build()) {
			var response = browser.send(request, BodyHandlers.ofString());
			assertThat(response.statusCode()).isEqualTo(413);
			assertThat(response.body()).contains("That file is too big", "25 MB");
		}
	}
}
