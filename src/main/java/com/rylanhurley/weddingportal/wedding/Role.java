package com.rylanhurley.weddingportal.wedding;

public enum Role {

	COUPLE("Couple"), PARENT("Parent"), WEDDING_PARTY("Wedding party");

	private final String label;

	Role(String label) {
		this.label = label;
	}

	public String getLabel() {
		return label;
	}
}
