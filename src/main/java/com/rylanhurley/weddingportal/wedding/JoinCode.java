package com.rylanhurley.weddingportal.wedding;

import java.security.SecureRandom;
import java.util.Locale;

/** Eight characters, about 850 billion possible codes. Leaves out I, L, O, 0 and 1, which people misread. */
final class JoinCode {

	static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
	static final int LENGTH = 8;

	private static final SecureRandom RANDOM = new SecureRandom();

	private JoinCode() {
	}

	static String random() {
		StringBuilder code = new StringBuilder(LENGTH);
		for (int i = 0; i < LENGTH; i++) {
			code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

	/** Accepts what people really type: lower case, spaces, with or without the dash. */
	static String clean(String typed) {
		return typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
	}

	static String display(String code) {
		return code.substring(0, 4) + "-" + code.substring(4);
	}
}
