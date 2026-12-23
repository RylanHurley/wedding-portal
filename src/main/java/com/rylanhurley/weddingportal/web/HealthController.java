package com.rylanhurley.weddingportal.web;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Asked by the host and the uptime check. Says ok only if the database answers too. */
@RestController
class HealthController {

	private final JdbcClient jdbc;

	HealthController(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@GetMapping("/health")
	String health() {
		jdbc.sql("select 1").query(Integer.class).single();
		return "ok";
	}
}
