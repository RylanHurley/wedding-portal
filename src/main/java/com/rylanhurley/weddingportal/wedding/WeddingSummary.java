package com.rylanhurley.weddingportal.wedding;

import java.time.LocalDate;
import java.util.UUID;

/** One line in the planner's list of weddings. */
public record WeddingSummary(UUID id, String name, LocalDate weddingDate, long people, long waiting) {
}
