package com.rylanhurley.weddingportal.person;

import java.time.Duration;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Slows down guessing. Kept in the database, so a restart doesn't hand out fresh tries. */
@Component
public class Limits {

	private final JdbcClient jdbc;

	Limits(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Counts this try first and looks second, so tries sent at the same moment can't slip past together.
	 * Call it outside a transaction, or the others can't see this try yet.
	 */
	public boolean allow(String action, String who, int most, Duration window) {
		jdbc.sql("delete from attempt where at < now() - interval '1 day'").update();
		jdbc.sql("insert into attempt (action, who) values (:action, :who)")
				.param("action", action).param("who", who).update();
		return jdbc.sql("""
				select count(*) from attempt
				where action = :action and who = :who and at > now() - make_interval(secs => :seconds)
				""")
				.param("action", action).param("who", who).param("seconds", window.toSeconds())
				.query(Long.class).single() <= most;
	}
}
