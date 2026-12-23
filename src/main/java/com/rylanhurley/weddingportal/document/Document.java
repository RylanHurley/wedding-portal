package com.rylanhurley.weddingportal.document;

import java.time.LocalDateTime;
import java.util.UUID;

import com.rylanhurley.weddingportal.wedding.Audience;

/**
 * A document with its newest published version. Version, body and date are null until it is first published.
 * Dates are in the planner's time zone.
 */
public record Document(UUID id, UUID weddingId, String title, String draft, Audience audience, boolean needsAgreement,
		Integer version, String body, LocalDateTime publishedAt) {

	public boolean isPublished() {
		return version != null;
	}

	public boolean hasDraft() {
		return draft != null;
	}

	/** What the planner sees in the editor: unfinished work if there is any. */
	public String editorText() {
		return draft != null ? draft : body;
	}
}
