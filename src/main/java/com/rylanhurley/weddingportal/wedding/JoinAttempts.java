package com.rylanhurley.weddingportal.wedding;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/** Stops code guessing: ten wrong codes locks that account out of joining for an hour. */
@Component
class JoinAttempts {

	static final int LIMIT = 10;
	static final Duration WINDOW = Duration.ofHours(1);

	private record Misses(int count, Instant until) {
	}

	private final Map<UUID, Misses> missesByPerson = new ConcurrentHashMap<>();
	private final Clock clock;

	JoinAttempts() {
		this(Clock.systemUTC());
	}

	JoinAttempts(Clock clock) {
		this.clock = clock;
	}

	boolean isLocked(UUID personId) {
		Misses misses = missesByPerson.get(personId);
		return misses != null && misses.count() >= LIMIT && clock.instant().isBefore(misses.until());
	}

	void recordMiss(UUID personId) {
		Instant now = clock.instant();
		missesByPerson.values().removeIf(misses -> !now.isBefore(misses.until()));
		missesByPerson.merge(personId, new Misses(1, now.plus(WINDOW)),
				(old, first) -> new Misses(old.count() + 1, first.until()));
	}
}
