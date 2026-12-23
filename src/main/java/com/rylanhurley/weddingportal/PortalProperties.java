package com.rylanhurley.weddingportal;

import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** The app refuses to start without a valid admin email. */
@Validated
@ConfigurationProperties("portal")
public record PortalProperties(@NotBlank @Email String adminEmail,
		@NotNull @DefaultValue("America/Chicago") ZoneId timeZone) {

	/** Today where the planner works, so nothing is marked late the evening before. */
	public LocalDate today() {
		return LocalDate.now(timeZone);
	}
}
