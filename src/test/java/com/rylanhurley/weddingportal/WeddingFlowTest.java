package com.rylanhurley.weddingportal;

import java.util.UUID;

import com.rylanhurley.weddingportal.person.PortalUser;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The normal day: a wedding is made, the couple types the code and they are in. */
class WeddingFlowTest extends PortalTest {

	@Test
	void thePlannerGetsAMessageToSendUntilTheCodeIsUsedUp() throws Exception {
		var boss = signIn("Planner");
		var wedding = wedding("Sofia & James");
		String code = planner.wedding(wedding).getJoinCode();
		mvc.perform(get("/planner/weddings/" + wedding).with(as(boss)))
				.andExpect(content().string(containsString("Open http://localhost/join and type this code: " + code)))
				.andExpect(content().string(containsString("sms:?&amp;body=Hi!%20I%20made")))
				.andExpect(content().string(containsString("mailto:?subject=Your%20wedding%20page&amp;body=Hi!%20I")));
		join(signIn("Sofia"), wedding);
		join(signIn("James"), wedding);
		mvc.perform(get("/planner/weddings/" + wedding).with(as(boss)))
				.andExpect(content().string(not(containsString("sms:"))));
	}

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
		mvc.perform(post("/join").with(as(sofia)).with(csrf()).param("code", typed)).andExpect(redirectedUrl("/home"));
		mvc.perform(get(page).with(as(plannerUser))).andExpect(content().string(containsString("sofia@example.com")));

		mvc.perform(get("/weddings").with(as(sofia))).andExpect(redirectedUrl("/weddings/" + wedding));
		mvc.perform(get("/weddings/{id}", wedding).with(as(sofia)))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Sofia &amp; James")))
				.andExpect(content().string(containsString("Saturday, the nineteenth of June")));
	}

	@Test
	void someoneInTwoWeddingsGetsAList() throws Exception {
		PortalUser sofia = member("Sofia", wedding("Sofia & James"));
		join(sofia, wedding("Priya & Dan"));
		mvc.perform(get("/weddings").with(as(sofia))).andExpect(content().string(containsString("Priya &amp; Dan")))
				.andExpect(content().string(containsString("Sofia &amp; James")));
	}

	@Test
	void joiningTwiceTakesOnlyOneSpot() throws Exception {
		UUID wedding = wedding("Sofia & James");
		PortalUser sofia = member("Sofia", wedding);
		join(sofia, wedding);
		assertThat(planner.people(wedding)).hasSize(1);
		assertThat(planner.wedding(wedding).getOpenSpots()).isEqualTo(1);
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
