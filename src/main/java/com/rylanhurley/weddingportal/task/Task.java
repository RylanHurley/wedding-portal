package com.rylanhurley.weddingportal.task;

import java.time.LocalDate;
import java.util.UUID;

public record Task(UUID id, UUID weddingId, String weddingName, String title, LocalDate dueDate, boolean forCouple,
		boolean done, boolean fromChecklist) {

	private static final int SOON_DAYS = 30;

	public boolean isLate(LocalDate today) {
		return !done && dueDate != null && dueDate.isBefore(today);
	}

	/** Worth showing now. Steps from the checklist without a date can wait; one she typed herself can't. */
	public boolean isSoon(LocalDate today) {
		return !done && (dueDate == null ? !fromChecklist : !dueDate.isAfter(today.plusDays(SOON_DAYS)));
	}

	public boolean isForLater(LocalDate today) {
		return !done && !isSoon(today);
	}
}
