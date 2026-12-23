package com.rylanhurley.weddingportal.task;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** One step of the list every new wedding starts with. Without an amount and unit it can happen any time. */
public record ChecklistItem(UUID id, String title, Integer amount, Unit unit, boolean forCouple) {

	public enum Unit {
		DAYS, WEEKS, MONTHS;

		public String label() {
			return name().toLowerCase();
		}

		LocalDate before(LocalDate wedding, int amount) {
			return wedding.minus(amount, ChronoUnit.valueOf(name()));
		}
	}

	public String when() {
		if (amount == null) {
			return "Any time";
		}
		String word = unit.label();
		return amount + " " + (amount == 1 ? word.substring(0, word.length() - 1) : word) + " before";
	}
}
