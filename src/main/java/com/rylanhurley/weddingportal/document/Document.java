package com.rylanhurley.weddingportal.document;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A document with its newest published version. Version, body and date are null until it is first published. */
public record Document(UUID id, UUID weddingId, String title, String draft, Audience audience, boolean needsAgreement,
		Integer version, String body, OffsetDateTime publishedAt) {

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
