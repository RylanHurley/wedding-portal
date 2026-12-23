package com.rylanhurley.weddingportal.wedding;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import org.hibernate.annotations.DynamicUpdate;

/** Saves only what changed, so editing the details can't undo someone joining at the same moment. */
@Entity
@DynamicUpdate
public class Wedding {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;
	private String name;
	private LocalDate weddingDate;
	private String place;
	private String joinCode;
	private int openSpots = 2;

	protected Wedding() {
	}

	Wedding(String name, LocalDate weddingDate) {
		this.name = name;
		this.weddingDate = weddingDate;
		replaceJoinCode();
	}

	void change(String name, LocalDate weddingDate, String place) {
		this.name = name;
		this.weddingDate = weddingDate;
		this.place = place;
	}

	void replaceJoinCode() {
		joinCode = JoinCode.random();
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public LocalDate getWeddingDate() {
		return weddingDate;
	}

	public String getPlace() {
		return place;
	}

	public String getJoinCode() {
		return JoinCode.display(joinCode);
	}

	/** How many more people the join code lets in. */
	public int getOpenSpots() {
		return openSpots;
	}
}
