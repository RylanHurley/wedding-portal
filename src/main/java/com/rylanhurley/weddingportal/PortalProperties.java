package com.rylanhurley.weddingportal;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** The app refuses to start without a valid admin email. */
@Validated
@ConfigurationProperties("portal")
public record PortalProperties(@NotBlank @Email String adminEmail) {
}
