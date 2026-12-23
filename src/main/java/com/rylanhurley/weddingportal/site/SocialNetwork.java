package com.rylanhurley.weddingportal.site;

import java.net.URI;
import java.util.Optional;

/** Turns whatever she has handy, a name or a copied link, into a safe link to that network and nowhere else. */
public enum SocialNetwork {

	INSTAGRAM("instagram.com", "https://www.instagram.com/"),
	FACEBOOK("facebook.com", "https://www.facebook.com/"),
	TIKTOK("tiktok.com", "https://www.tiktok.com/@");

	private final String domain;
	private final String profile;

	SocialNetwork(String domain, String profile) {
		this.domain = domain;
		this.profile = profile;
	}

	/** Empty text for an empty box. Nothing at all if it isn't a name or a link to this network. */
	public Optional<String> link(String typed) {
		String text = typed.trim();
		if (text.isEmpty()) {
			return Optional.of("");
		}
		if (text.matches("@?[A-Za-z0-9._]{1,60}") && !text.toLowerCase().contains(domain)) {
			return Optional.of(profile + text.replace("@", ""));
		}
		try {
			URI link = URI.create(text.matches("(?i)https?://.*") ? text : "https://" + text);
			String host = link.getHost() == null ? "" : link.getHost().toLowerCase();
			boolean theirs = host.equals(domain) || host.endsWith("." + domain);
			if (!theirs || link.getRawUserInfo() != null || link.getPort() != -1 || link.getRawPath().length() < 2) {
				return Optional.empty();
			}
			// Copied links end in tracking codes. Only Facebook ever needs that part, for people without a name.
			boolean needsQuery = this == FACEBOOK && "/profile.php".equals(link.getRawPath()) && link.getRawQuery() != null;
			return Optional.of("https://" + host + link.getRawPath() + (needsQuery ? "?" + link.getRawQuery() : ""));
		}
		catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}
}
