package com.rylanhurley.weddingportal.file;

import java.time.LocalDateTime;
import java.util.UUID;

import com.rylanhurley.weddingportal.wedding.Audience;

/** Everything about a file except its contents. */
public record SharedFile(UUID id, String name, String contentType, long size, Audience audience,
		LocalDateTime uploadedAt) {

	public boolean isImage() {
		return contentType.startsWith("image/");
	}

	public String readableSize() {
		return size < 1024 * 1024 ? Math.max(1, size / 1024) + " KB" : size / (1024 * 1024) + " MB";
	}
}
