package com.rylanhurley.weddingportal;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.wedding.MemberService.JoinResult;
import com.rylanhurley.weddingportal.wedding.MemberService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Each test is someone trying to get at something that isn't theirs. */
class BreakInTest extends PortalTest {

	private static final Set<String> OPEN_TO_EVERYONE = Set.of("/", "/photo", "/login", "/login/email", "/login/code", "/join",
			"/join/account", "/error", "/health");

	@Autowired
	RequestMappingHandlerMapping requestMappingHandlerMapping;
	@Autowired
	MemberService members;

	@Test
	void everyPageExceptThePublicOnesNeedsASignIn() throws Exception {
		int checked = 0;
		for (var route : requestMappingHandlerMapping.getHandlerMethods().keySet()) {
			for (String path : route.getPatternValues()) {
				if (OPEN_TO_EVERYONE.contains(path)) {
					continue;
				}
				for (RequestMethod method : route.getMethodsCondition().getMethods()) {
					mvc.perform(call(method, path).with(csrf()))
							.andExpect(status().isFound())
							.andExpect(header().string("Location", endsWith("/login")));
					checked++;
				}
			}
		}
		assertThat(checked).isGreaterThanOrEqualTo(10);
	}

	@Test
	void aFormWithANullCharacterIsTurnedAway() throws Exception {
		mvc.perform(call(RequestMethod.POST, "/join").param("code", "AB\0CD").with(csrf())).andExpect(status().isBadRequest());
		mvc.perform(call(RequestMethod.POST, "/login/email").param("email", "a\0@example.com").with(csrf()))
				.andExpect(status().isBadRequest());
		mvc.perform(call(RequestMethod.POST, "/planner/weddings").param("name", "A\0B").with(as(signIn("Planner"))).with(csrf()))
				.andExpect(status().isBadRequest());
	}

	@Test
	void clientsCannotUseAnyPlannerPage() throws Exception {
		UUID wedding = wedding("Sofia & James");
		PortalUser sofia = member("Sofia", wedding);
		int checked = 0;
		for (var route : requestMappingHandlerMapping.getHandlerMethods().keySet()) {
			for (String path : route.getPatternValues()) {
				if (!path.startsWith("/planner")) {
					continue;
				}
				for (RequestMethod method : route.getMethodsCondition().getMethods()) {
					mvc.perform(call(method, path).with(as(sofia)).with(csrf())).andExpect(status().isForbidden());
					checked++;
				}
			}
		}
		assertThat(checked).isGreaterThanOrEqualTo(6);
	}

	private static MockHttpServletRequestBuilder call(RequestMethod method, String path) {
		return request(HttpMethod.valueOf(method.name()), path.replaceAll("\\{[^}]+}", UUID.randomUUID().toString()));
	}

	@Test
	void changingTheIdInTheLinkDoesNotOpenAnotherWedding() throws Exception {
		UUID hers = wedding("Sofia & James");
		UUID someoneElses = wedding("Priya & Dan");
		PortalUser sofia = member("Sofia", hers);
		member("Priya", someoneElses);

		mvc.perform(get("/weddings/{id}", hers).with(as(sofia))).andExpect(status().isOk());
		mvc.perform(get("/weddings/{id}", someoneElses).with(as(sofia)))
				.andExpect(status().isNotFound())
				.andExpect(content().string(not(containsString("Priya"))));
		mvc.perform(get("/weddings/{id}", UUID.randomUUID()).with(as(sofia))).andExpect(status().isNotFound());
	}

	@Test
	void aForwardedCodeStopsWorkingOnceTheCoupleIsIn() throws Exception {
		UUID wedding = wedding("Sofia & James");
		member("Sofia", wedding);
		member("James", wedding);
		PortalUser stranger = signIn("Stranger");
		mvc.perform(post("/join").with(as(stranger)).with(csrf()).param("code", planner.wedding(wedding).getJoinCode()))
				.andExpect(flash().attribute("problem", JoinResult.CODE_USED_UP));
		mvc.perform(get("/weddings/{id}", wedding).with(as(stranger))).andExpect(status().isNotFound());

		mvc.perform(post("/planner/weddings/{w}/let-one-more-in", wedding).with(as(signIn("Planner"))).with(csrf()));
		join(stranger, wedding);
		mvc.perform(get("/weddings/{id}", wedding).with(as(stranger))).andExpect(status().isOk());
		assertThat(planner.wedding(wedding).getOpenSpots()).isZero();
	}

	@Test
	void aRushOfPeopleWithTheCodeStillOnlyGetsTwoIn() throws Exception {
		List<PortalUser> crowd = IntStream.range(0, 12).mapToObj(i -> signIn("Guest" + i)).toList();
		// Several rounds, because one rush can miss a mistake by luck.
		for (int round = 1; round <= 8; round++) {
			String code = planner.wedding(wedding("Wedding " + round)).getJoinCode();
			try (var pool = Executors.newFixedThreadPool(12)) {
				for (var done : pool.invokeAll(crowd.stream()
						.<Callable<JoinResult>>map(user -> () -> members.join(user.personId(), code)).toList())) {
					done.get();
				}
			}
			assertThat(count("membership")).isEqualTo(2 * round);
		}
	}

	@Test
	void removedPeopleLoseAccessAtOnceAndTheOldCodeStopsWorking() throws Exception {
		UUID wedding = wedding("Sofia & James");
		String oldCode = planner.wedding(wedding).getJoinCode();
		PortalUser jake = member("Jake", wedding);
		mvc.perform(get("/weddings/{id}", wedding).with(as(jake))).andExpect(status().isOk());

		planner.remove(wedding, membershipOf(jake, wedding));
		mvc.perform(get("/weddings/{id}", wedding).with(as(jake))).andExpect(status().isNotFound());

		mvc.perform(post("/join").with(as(jake)).with(csrf()).param("code", oldCode))
				.andExpect(flash().attribute("problem", JoinResult.WRONG_CODE));
		mvc.perform(get("/weddings/{id}", wedding).with(as(jake))).andExpect(status().isNotFound());
	}

	@Test
	void aPersonCannotBeRemovedThroughADifferentWedding() throws Exception {
		UUID wedding = wedding("Sofia & James");
		UUID other = wedding("Priya & Dan");
		PortalUser sofia = member("Sofia", wedding);
		UUID membership = membershipOf(sofia, wedding);
		PortalUser plannerUser = signIn("Planner");

		mvc.perform(post("/planner/weddings/{w}/people/{m}/remove", other, membership).with(as(plannerUser)).with(csrf()))
				.andExpect(status().isNotFound());
		assertThat(planner.people(wedding)).hasSize(1);
	}

	@Test
	void formsForgedByAnotherSiteAreRefused() throws Exception {
		UUID wedding = wedding("Sofia & James");
		mvc.perform(post("/planner/weddings").with(as(signIn("Planner"))).param("name", "Forged"))
				.andExpect(status().isForbidden());
		mvc.perform(post("/join").with(as(signIn("Sofia"))).param("code", planner.wedding(wedding).getJoinCode()))
				.andExpect(status().isForbidden());
		assertThat(count("wedding")).isEqualTo(1);
		assertThat(count("membership")).isZero();
	}

	@Test
	void guessingCodesLocksTheAccountEvenIfTheNextGuessIsRight() throws Exception {
		UUID wedding = wedding("Sofia & James");
		PortalUser guesser = signIn("Guesser");
		for (int i = 0; i < 10; i++) {
			mvc.perform(post("/join").with(as(guesser)).with(csrf()).param("code", "WRONG" + i))
					.andExpect(flash().attribute("problem", JoinResult.WRONG_CODE));
		}
		mvc.perform(post("/join").with(as(guesser)).with(csrf()).param("code", planner.wedding(wedding).getJoinCode()))
				.andExpect(flash().attribute("problem", JoinResult.LOCKED));
		assertThat(count("membership")).isZero();
	}

	@Test
	void guessingCodesWithoutAnAccountLocksThatAddress() throws Exception {
		String code = planner.wedding(wedding("Sofia & James")).getJoinCode();
		for (int i = 0; i < 60; i++) {
			mvc.perform(post("/join").with(csrf()).param("code", "WRONG" + i))
					.andExpect(flash().attribute("problem", JoinResult.WRONG_CODE));
		}
		mvc.perform(post("/join").with(csrf()).param("code", code))
				.andExpect(flash().attribute("problem", JoinResult.LOCKED));
	}

	@Test
	void aReplacedCodeStopsWorking() throws Exception {
		UUID wedding = wedding("Sofia & James");
		String oldCode = planner.wedding(wedding).getJoinCode();
		planner.replaceJoinCode(wedding);

		mvc.perform(post("/join").with(as(signIn("Late"))).with(csrf()).param("code", oldCode))
				.andExpect(flash().attribute("problem", JoinResult.WRONG_CODE));
		assertThat(count("membership")).isZero();
	}

	@Test
	void codeTypedIntoANameIsShownAsTextNotRun() throws Exception {
		UUID wedding = wedding("<script>alert(1)</script>");
		PortalUser sofia = member("Sofia", wedding);
		for (var page : new MockHttpServletRequestBuilder[] {
				get("/weddings/{id}", wedding).with(as(sofia)),
				get("/planner/weddings/{id}", wedding).with(as(signIn("Planner"))) }) {
			mvc.perform(page)
					.andExpect(content().string(not(containsString("<script>"))))
					.andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")));
		}
	}

	@Test
	void pagesNobodyHasListedAreRefused() throws Exception {
		mvc.perform(get("/actuator/env").with(as(signIn("Planner")))).andExpect(status().isForbidden());
		mvc.perform(get("/dev-login")).andExpect(status().isFound())
				.andExpect(header().string("Location", endsWith("/login")));
	}
}
