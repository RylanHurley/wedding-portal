package com.rylanhurley.weddingportal.wedding;

import java.time.Clock;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JoinCodeTest {

	@Test
	void codesAreEightClearCharactersAndDoNotRepeat() {
		Set<String> codes = new HashSet<>();
		for (int i = 0; i < 10_000; i++) {
			String code = JoinCode.random();
			assertThat(code).matches("[A-HJKMNP-Z2-9]{8}");
			codes.add(code);
		}
		assertThat(codes).hasSize(10_000);
	}

	@Test
	void aCodeCanBeTypedHoweverPeopleTypeIt() {
		assertThat(JoinCode.clean(" abcd-2345 ")).isEqualTo("ABCD2345");
		assertThat(JoinCode.clean(JoinCode.display("ABCD2345"))).isEqualTo("ABCD2345");
	}

	@Test
	void theLockLiftsAfterAnHourAndOnlyAffectsThatPerson() {
		AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-22T12:00:00Z"));
		Clock clock = ((InstantSource) now::get).withZone(ZoneOffset.UTC);
		JoinAttempts attempts = new JoinAttempts(clock);
		UUID guesser = UUID.randomUUID();

		for (int i = 0; i < JoinAttempts.LIMIT; i++) {
			assertThat(attempts.isLocked(guesser)).isFalse();
			attempts.recordMiss(guesser);
		}
		assertThat(attempts.isLocked(guesser)).isTrue();
		assertThat(attempts.isLocked(UUID.randomUUID())).isFalse();

		now.updateAndGet(time -> time.plus(JoinAttempts.WINDOW));
		assertThat(attempts.isLocked(guesser)).isFalse();
	}
}
