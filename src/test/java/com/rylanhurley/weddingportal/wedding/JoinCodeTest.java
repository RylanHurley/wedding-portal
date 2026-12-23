package com.rylanhurley.weddingportal.wedding;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JoinCodeTest {

	@Test
	void codesAreEightClearCharactersAndDoNotRepeat() {
		Set<String> codes = new HashSet<>();
		for (int i = 0; i < 10_000; i++) {
			String code = JoinCode.random();
			assertThat(code).matches("[A-HJKMNP-Z2-9]{8}");
			codes.add(code);
		}
		assertThat(codes).hasSize(10_000);
	}

	@Test
	void aCodeCanBeTypedHoweverPeopleTypeIt() {
		assertThat(JoinCode.clean(" abcd-2345 ")).isEqualTo("ABCD2345");
		assertThat(JoinCode.clean(JoinCode.display("ABCD2345"))).isEqualTo("ABCD2345");
	}
}
