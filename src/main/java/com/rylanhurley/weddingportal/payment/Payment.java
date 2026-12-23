package com.rylanhurley.weddingportal.payment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record Payment(UUID id, String title, BigDecimal amount, LocalDate dueDate, LocalDate receivedOn) {

	public boolean isReceived() {
		return receivedOn != null;
	}

	public boolean isLate(LocalDate today) {
		return !isReceived() && dueDate != null && dueDate.isBefore(today);
	}
}
