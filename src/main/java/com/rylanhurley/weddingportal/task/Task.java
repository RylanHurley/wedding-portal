package com.rylanhurley.weddingportal.task;

import java.time.LocalDate;
import java.util.UUID;

public record Task(UUID id, UUID weddingId, String weddingName, String title, LocalDate dueDate, boolean forCouple,
		boolean done) {

	public boolean isLate(LocalDate today) {
		return !done && dueDate != null && dueDate.isBefore(today);
	}
}
