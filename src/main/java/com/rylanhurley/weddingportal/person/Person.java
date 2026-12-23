package com.rylanhurley.weddingportal.person;

import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Read-only here: {@link PortalUserService} writes the row at sign-in. */
@Entity
public class Person {

	@Id
	private UUID id;
	private String name;
	private String email;

	protected Person() {
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getEmail() {
		return email;
	}
}
