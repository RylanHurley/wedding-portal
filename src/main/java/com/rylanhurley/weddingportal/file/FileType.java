package com.rylanhurley.weddingportal.file;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Decides a file's type from its first bytes, never from its name or what the browser claims.
 * Only pictures and PDFs open in the browser. Everything else, web pages included, can only be downloaded.
 */
final class FileType {

	static final String DOWNLOAD_ONLY = "application/octet-stream";

	/** How much of the start of a file it takes to tell. */
	static final int BYTES_NEEDED = 12;

	private FileType() {
	}

	static String of(byte[] content) {
		if (startsWith(content, 0, "%PDF-")) {
			return "application/pdf";
		}
		if (startsWith(content, 0, "\u0089PNG\r\n\u001a\n")) {
			return "image/png";
		}
		if (startsWith(content, 0, "\u00ff\u00d8\u00ff")) {
			return "image/jpeg";
		}
		if (startsWith(content, 0, "GIF8")) {
			return "image/gif";
		}
		if (startsWith(content, 0, "RIFF") && startsWith(content, 8, "WEBP")) {
			return "image/webp";
		}
		return DOWNLOAD_ONLY;
	}

	private static boolean startsWith(byte[] content, int from, String signature) {
		byte[] expected = signature.getBytes(StandardCharsets.ISO_8859_1);
		return content.length >= from + expected.length
				&& Arrays.equals(content, from, from + expected.length, expected, 0, expected.length);
	}
}
