package com.rylanhurley.weddingportal;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SignInTest extends PortalTest {

	@Test
	void theSignInButtonGoesToGoogle() throws Exception {
		mvc.perform(get("/oauth2/authorization/google"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", startsWith("https://accounts.google.com/")));
	}

	@Test
	void onlyThePlannersGoogleAccountIsAdmin() {
		assertThat(users.signIn(providerUser(GOOGLE, "1", "Planner@Example.com", true, "Planner")).isAdmin()).isTrue();
		assertThat(users.signIn(providerUser(GOOGLE, "2", "other@example.com", true, "Other")).isAdmin()).isFalse();
	}

	@Test
	void thePlannersEmailOnAnotherProviderIsNotAdmin() {
		var fake = providerUser("https://login.example.com", "1", PLANNER_EMAIL, true, "Fake");
		assertThat(users.signIn(fake).isAdmin()).isFalse();
	}

	@Test
	void anUnconfirmedEmailCannotSignIn() {
		for (Boolean verified : new Boolean[] { false, null }) {
			assertThatThrownBy(() -> users.signIn(providerUser(GOOGLE, "1", PLANNER_EMAIL, verified, "Fake")))
					.isInstanceOf(OAuth2AuthenticationException.class);
		}
		assertThat(count("person")).isZero();
	}

	@Test
	void signingInAgainKeepsTheSameAccountEvenWithANewEmail() {
		var first = users.signIn(providerUser(GOOGLE, "7", "old@example.com", true, "Sofia"));
		var second = users.signIn(providerUser(GOOGLE, "7", "new@example.com", true, null));
		assertThat(second.personId()).isEqualTo(first.personId());
		assertThat(jdbc.sql("select email || ' ' || name from person").query(String.class).single())
				.isEqualTo("new@example.com new@example.com");
	}
}
