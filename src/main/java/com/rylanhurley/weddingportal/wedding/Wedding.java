package com.rylanhurley.weddingportal.wedding;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Wedding {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;
	private String name;
	private LocalDate weddingDate;
	private String place;
	private String joinCode;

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
}
