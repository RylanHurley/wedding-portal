package com.rylanhurley.weddingportal.search;

import java.util.UUID;

public record SearchResult(String kind, UUID id, String title, UUID weddingId, String weddingName) {

	public String link() {
		String wedding = "/planner/weddings/" + weddingId;
		return switch (kind) {
			case "File" -> wedding + "/files/" + id;
			case "Document" -> wedding + "/documents/" + id;
			case "Link" -> wedding + "#links";
			case "Private note" -> wedding + "#notes";
			case "To-do" -> wedding + "#todo";
			default -> wedding;
		};
	}
}
