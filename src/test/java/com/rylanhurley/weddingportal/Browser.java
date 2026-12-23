package com.rylanhurley.weddingportal;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.servlet.http.Cookie;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.web.support.WebTestUtils;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** One person's phone: keeps its own cookies, follows redirects, and only sends forms with the page's own token. */
class Browser {

	private static final Pattern FORM_TOKEN = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

	final Map<String, Cookie> cookies = new HashMap<>();
	private final MockMvc mvc;
	private final CsrfTokenRepository formTokens;
	private MockHttpSession session = new MockHttpSession();
	String path;
	String page = "";
	int status;

	Browser(MockMvc mvc, CsrfTokenRepository formTokens) {
		this.mvc = mvc;
		this.formTokens = formTokens;
	}

	Browser open(String address) throws Exception {
		return send(get(URI.create(address)), address);
	}

	Browser submit(String address, String... params) throws Exception {
		var request = post(URI.create(address));
		var token = FORM_TOKEN.matcher(page);
		if (token.find()) {
			request.param("_csrf", token.group(1));
		}
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return send(request, address);
	}

	/** Goes to Google and comes back as this person. */
	Browser google(FakeInternet internet, String subject, String email, boolean verified, String name) throws Exception {
		open("/oauth2/authorization/google");
		return backFromGoogle(internet, subject, email, verified, name);
	}

	Browser backFromGoogle(FakeInternet internet, String subject, String email, boolean verified, String name)
			throws Exception {
		var asked = UriComponentsBuilder.fromUriString(path).build().getQueryParams();
		internet.googleWillSay(subject, email, verified, name, asked.getFirst("nonce"));
		return open("/login/oauth2/code/google?code=x&state=" + asked.getFirst("state"));
	}

	/** What a restart or a new version of the server does: anything it only had in memory is gone. */
	void serverRestarts() {
		session = new MockHttpSession();
	}

	/** The csrf() helper in other tests swaps in a fake for the whole app. This puts the site's own back. */
	private MockHttpServletRequest realFormProtection(MockHttpServletRequest request) {
		WebTestUtils.setCsrfTokenRepository(request, formTokens);
		return request;
	}

	private Browser send(MockHttpServletRequestBuilder request, String address) throws Exception {
		if (session.isInvalid()) {
			session = new MockHttpSession();
		}
		request.session(session).secure(true).with(this::realFormProtection);
		if (!cookies.isEmpty()) {
			request.cookie(cookies.values().toArray(Cookie[]::new));
		}
		MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
		for (Cookie cookie : response.getCookies()) {
			if (cookie.getMaxAge() == 0) {
				cookies.remove(cookie.getName());
			}
			else {
				cookies.put(cookie.getName(), cookie);
			}
		}
		path = address;
		status = response.getStatus();
		String next = response.getRedirectedUrl();
		if (next == null) {
			page = response.getContentAsString();
			return this;
		}
		if (next.startsWith("https://accounts.google.com")) {
			path = next;
			return this;
		}
		return open(next.replaceFirst("^https?://localhost(:\\d+)?", ""));
	}
}
