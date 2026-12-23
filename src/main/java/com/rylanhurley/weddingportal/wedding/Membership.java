package com.rylanhurley.weddingportal.wedding;

import java.util.UUID;

import com.rylanhurley.weddingportal.person.Person;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

/** One person in one wedding. Created by {@link MemberService#join}. */
@Entity
public class Membership {

	@Id
	private UUID id;
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Wedding wedding;
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Person person;
	@Enumerated(EnumType.STRING)
	private Role role;

	protected Membership() {
	}

	void setRole(Role role) {
		this.role = role;
	}

	public UUID getId() {
		return id;
	}

	public Wedding getWedding() {
		return wedding;
	}

	public Person getPerson() {
		return person;
	}

	public Role getRole() {
		return role;
	}

	public boolean isWaiting() {
		return role == null;
	}
}
