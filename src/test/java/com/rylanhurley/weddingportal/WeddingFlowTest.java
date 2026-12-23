package com.rylanhurley.weddingportal;

import java.util.UUID;

import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.wedding.Role;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The normal day: a wedding is made, someone joins, the planner lets them in. */
class WeddingFlowTest extends PortalTest {

	@Test
	void fromNewWeddingToACoupleSeeingIt() throws Exception {
		PortalUser plannerUser = signIn("Planner");
		PortalUser sofia = signIn("Sofia");
		mvc.perform(get("/home").with(as(plannerUser))).andExpect(redirectedUrl("/planner"));
		mvc.perform(get("/home").with(as(sofia))).andExpect(redirectedUrl("/weddings"));
		mvc.perform(get("/weddings").with(as(sofia))).andExpect(redirectedUrl("/join"));

		String page = mvc.perform(post("/planner/weddings").with(as(plannerUser)).with(csrf())
				.param("name", " Sofia & James ").param("date", "2027-06-19"))
				.andExpect(status().isFound()).andReturn().getResponse().getRedirectedUrl();
		UUID wedding = UUID.fromString(page.substring(page.lastIndexOf('/') + 1));

		String typed = planner.wedding(wedding).getJoinCode().toLowerCase().replace("-", " ");
		mvc.perform(post("/join").with(as(sofia)).with(csrf()).param("code", typed)).andExpect(redirectedUrl("/weddings"));
		mvc.perform(get("/planner").with(as(plannerUser))).andExpect(content().string(containsString("1 waiting")));
		mvc.perform(get(page).with(as(plannerUser))).andExpect(content().string(containsString("sofia@example.com")));

		mvc.perform(post(page + "/people/{m}/role", membershipOf(sofia, wedding)).with(as(plannerUser)).with(csrf())
				.param("role", "COUPLE")).andExpect(redirectedUrl(page));
		mvc.perform(get("/weddings/{id}", wedding).with(as(sofia)))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Sofia &amp; James")))
				.andExpect(content().string(containsString("Saturday, the nineteenth of June")))
				.andExpect(content().string(containsString("Couple")));
	}

	@Test
	void onePersonCanBeInTwoWeddingsWithDifferentRoles() throws Exception {
		UUID first = wedding("Sofia & James");
		UUID second = wedding("Priya & Dan");
		PortalUser maria = member("Maria", first, Role.PARENT);
		join(maria, second);
		planner.assignRole(second, membershipOf(maria, second), Role.WEDDING_PARTY);

		mvc.perform(get("/weddings/{id}", first).with(as(maria))).andExpect(content().string(containsString("Parent")));
		mvc.perform(get("/weddings/{id}", second).with(as(maria)))
				.andExpect(content().string(containsString("Wedding party")));
	}

	@Test
	void joiningTwiceChangesNothing() throws Exception {
		UUID wedding = wedding("Sofia & James");
		PortalUser sofia = member("Sofia", wedding, Role.COUPLE);
		join(sofia, wedding);
		assertThat(planner.people(wedding)).singleElement()
				.satisfies(m -> assertThat(m.getRole()).isEqualTo(Role.COUPLE));
	}

	@Test
	void badInputIsRefusedWithoutSavingAnything() throws Exception {
		PortalUser plannerUser = signIn("Planner");
		for (String name : new String[] { "", "   ", "x".repeat(121) }) {
			mvc.perform(post("/planner/weddings").with(as(plannerUser)).with(csrf()).param("name", name))
					.andExpect(status().isBadRequest());
		}
		mvc.perform(post("/planner/weddings").with(as(plannerUser)).with(csrf()).param("name", "A").param("date", "soon"))
				.andExpect(status().isBadRequest());
		assertThat(count("wedding")).isZero();
	}
}
