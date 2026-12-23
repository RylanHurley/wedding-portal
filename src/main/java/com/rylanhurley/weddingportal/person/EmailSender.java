package com.rylanhurley.weddingportal.person;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.rylanhurley.weddingportal.PortalProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Sends plain emails through Resend. Without a key, the site only offers Google sign-in. */
@Component
public class EmailSender {

	private static final Logger log = LoggerFactory.getLogger(EmailSender.class);

	private final PortalProperties.EmailSettings settings;
	private final RestClient http;

	EmailSender(PortalProperties portal) {
		this.settings = portal.email();
		var timeouts = new SimpleClientHttpRequestFactory();
		timeouts.setConnectTimeout(Duration.ofSeconds(10));
		timeouts.setReadTimeout(Duration.ofSeconds(20));
		this.http = RestClient.builder().requestFactory(timeouts).build();
	}

	public boolean isReady() {
		return !settings.apiKey().isBlank() && !settings.from().isBlank();
	}

	/** Returns at once. The wait would tell a stranger which addresses have an account. */
	public void send(String to, String subject, String text) {
		Thread.ofVirtual().start(() -> {
			try {
				http.post().uri(settings.api()).contentType(MediaType.APPLICATION_JSON)
						.headers(headers -> headers.setBearerAuth(settings.apiKey()))
						.body(Map.of("from", settings.from(), "to", List.of(to), "subject", subject, "text", text))
						.retrieve().toBodilessEntity();
			}
			catch (RestClientException e) {
				log.error("An email could not be sent: {}", e.getClass().getSimpleName());
			}
		});
	}
}
