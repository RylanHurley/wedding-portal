package com.rylanhurley.weddingportal.web;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InvitationTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

	private static Invitation on(int year, int month, int day) {
		return Invitation.of("Sofia & James", LocalDate.of(year, month, day), null, TODAY);
	}

	@Test
	void writesTheDateInWords() {
		assertThat(on(2027, 6, 19).day()).isEqualTo("Saturday, the nineteenth of June");
		assertThat(on(2027, 6, 19).year()).isEqualTo("two thousand twenty-seven");
		assertThat(on(2030, 1, 31).day()).isEqualTo("Thursday, the thirty-first of January");
		assertThat(on(2030, 1, 31).year()).isEqualTo("two thousand thirty");
	}

	@Test
	void countsTheDays() {
		assertThat(on(2026, 12, 23).daysToGo()).isEqualTo(1);
		assertThat(on(2026, 12, 22).daysToGo()).isZero();
		assertThat(on(2026, 12, 21).daysToGo()).isNull();
		assertThat(Invitation.of("Sofia & James", null, null, TODAY).daysToGo()).isNull();
	}

	@Test
	void splitsTwoNamesAndLeavesAnythingElseWhole() {
		assertThat(on(2027, 6, 19)).extracting(Invitation::first, Invitation::second).containsExactly("Sofia", "James");
		assertThat(Invitation.of("Priya and Dan", null, null, TODAY).second()).isEqualTo("Dan");
		assertThat(Invitation.of("Sandy", null, null, TODAY)).extracting(Invitation::first, Invitation::second)
				.containsExactly("Sandy", null);
	}
}
