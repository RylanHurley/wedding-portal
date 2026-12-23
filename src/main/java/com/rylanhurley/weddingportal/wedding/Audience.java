package com.rylanhurley.weddingportal.wedding;

/** Who a shared item is for. */
public enum Audience {

	COUPLE("The couple"), EVERYONE("Everyone in this wedding"), PLANNER("Only me");

	private final String label;

	Audience(String label) {
		this.label = label;
	}

	public String getLabel() {
		return label;
	}

	public boolean includes(Role role) {
		return this == EVERYONE || this == COUPLE && role == Role.COUPLE;
	}
}
