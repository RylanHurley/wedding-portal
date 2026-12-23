package com.rylanhurley.weddingportal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

/** Stands in for Google and for the email service, so tests use the portal's real sign-in code without the internet. */
class FakeInternet {

	record Mail(String to, String subject, String text) {

		String code() {
			var digits = Pattern.compile("\\b\\d{6}\\b").matcher(text);
			return digits.find() ? digits.group() : null;
		}
	}

	private final List<Mail> mails = new CopyOnWriteArrayList<>();
	private final HttpServer server;
	private final RSAKey key;
	private volatile JWTClaimsSet googleAnswer;
	volatile int emailStatus = 200;
	volatile int refused;
	volatile String lastKey;

	FakeInternet() {
		try {
			key = new RSAKeyGenerator(2048).keyID("test").generate();
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		}
		catch (JOSEException | IOException e) {
			throw new IllegalStateException(e);
		}
		answer("/token", body -> Map.of("access_token", "a", "token_type", "Bearer", "expires_in", 3600,
				"scope", "openid profile email", "id_token", signed(googleAnswer)));
		answer("/keys", body -> new JWKSet(key).toJSONObject());
		answer("/userinfo", body -> googleAnswer.toJSONObject());
		answer("/emails", body -> {
			var mail = JSONObjectUtils.parse(body);
			if (emailStatus == 200) {
				mails.add(new Mail(JSONObjectUtils.getStringList(mail, "to").getFirst(),
						(String) mail.get("subject"), (String) mail.get("text")));
			}
			else {
				refused++;
			}
			return Map.of("id", "1");
		});
		server.start();
	}

	String address(String path) {
		return "http://localhost:" + server.getAddress().getPort() + path;
	}

	void reset() {
		mails.clear();
		emailStatus = 200;
		refused = 0;
	}

	List<Mail> mails() {
		return mails;
	}

	/** Emails are sent in the background, so give one a moment to arrive. */
	Mail waitForMail(int number) throws InterruptedException {
		for (int i = 0; i < 200 && mails.size() < number; i++) {
			Thread.sleep(25);
		}
		return mails.get(number - 1);
	}

	/** What Google will say about the next person who signs in. */
	void googleWillSay(String subject, String email, boolean verified, String name, String nonce) {
		googleAnswer = new JWTClaimsSet.Builder().issuer("https://accounts.google.com").audience("test")
				.subject(subject).claim("email", email).claim("email_verified", verified).claim("name", name)
				.claim("nonce", nonce).issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(600)))
				.build();
	}

	private String signed(JWTClaimsSet claims) throws JOSEException {
		var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims);
		jwt.sign(new RSASSASigner(key));
		return jwt.serialize();
	}

	private interface Answer {
		Map<String, Object> to(String body) throws Exception;
	}

	private void answer(String path, Answer answer) {
		server.createContext(path, exchange -> {
			try (exchange) {
				if (path.equals("/emails")) {
					lastKey = exchange.getRequestHeaders().getFirst("Authorization");
				}
				byte[] json = JSONObjectUtils.toJSONString(answer.to(
						new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)))
						.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/json");
				exchange.sendResponseHeaders(path.equals("/emails") ? emailStatus : 200, json.length);
				exchange.getResponseBody().write(json);
			}
			catch (Exception e) {
				throw new UncheckedIOException(new IOException(e));
			}
		});
	}
}
