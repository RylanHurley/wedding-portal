package com.rylanhurley.weddingportal.site;

/** What the public website says. Anything left empty isn't shown. */
public record Site(String name, String tagline, String about, String email, String phone, String instagram,
		String facebook, String tiktok, String photoVersion) {

	public boolean hasPhoto() {
		return !photoVersion.isEmpty();
	}

	public boolean hasContact() {
		return !(email + phone + instagram + facebook + tiktok).isEmpty();
	}

	/** Only what a phone can dial. */
	public String dial() {
		return phone.replaceAll("[^0-9+]", "");
	}
}
