package com.rylanhurley.weddingportal;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import com.rylanhurley.weddingportal.person.EmailCodes;
import com.rylanhurley.weddingportal.person.Limits;
import com.rylanhurley.weddingportal.person.PortalUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.csrf.CsrfTokenRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Making an account, signing in with Google or an emailed code, and staying signed in. */
class SignInTest extends PortalTest {

	private static final String SIGN_IN = "__Host-signin";

	@Autowired
	EmailCodes codes;
	@Autowired
	Limits limits;
	@Autowired
	CsrfTokenRepository formTokens;

	UUID wedding;
	Browser phone;

	@BeforeEach
	void aPhone() {
		wedding = wedding("Sofia & James");
		phone = browser();
	}

	private Browser browser() {
		return new Browser(mvc, formTokens);
	}

	private String weddingCode() {
		return planner.wedding(wedding).getJoinCode();
	}

	private Browser joinByEmail(Browser browser, String email, String name) throws Exception {
		int before = INTERNET.mails().size();
		browser.open("/join").submit("/join", "code", weddingCode());
		browser.submit("/login/email", "email", email, "name", name);
		return browser.submit("/login/code", "code", INTERNET.waitForMail(before + 1).code());
	}

	@Test
	void aCodeAnEmailAndTheyAreIn() throws Exception {
		phone.open("/").open("/login").open("/join").submit("/join", "code", weddingCode().toLowerCase());
		assertThat(phone.path).isEqualTo("/join/account");
		assertThat(phone.page).contains("Sofia &amp; James", "Continue with Google");
		phone.submit("/login/email", "email", " Sofia@Example.com ", "name", "Sofia Reyes");
		assertThat(phone.page).contains("We sent a 6-digit code to", "Sofia@Example.com");

		var mail = INTERNET.waitForMail(1);
		assertThat(mail.to()).isEqualTo("Sofia@Example.com");
		assertThat(mail.subject()).startsWith(mail.code());
		assertThat(mail.text()).contains("don't share it");
		assertThat(INTERNET.lastKey).isEqualTo("Bearer test-key");
		phone.submit("/login/code", "code", mail.code().substring(0, 3) + " " + mail.code().substring(3));

		assertThat(phone.path).isEqualTo("/weddings/" + wedding);
		assertThat(phone.page).contains("Sofia");
		assertThat(planner.people(wedding)).singleElement()
				.satisfies(m -> assertThat(m.getPerson().getName()).isEqualTo("Sofia Reyes"));
	}

	@Test
	void onlySomeoneSignedInIsOfferedSignOut() throws Exception {
		assertThat(phone.open("/join").page).contains("Already have an account?").doesNotContain("Sign out");
		phone.google(INTERNET, "g2", "maya@example.com", true, "Maya");
		assertThat(phone.open("/join").page).contains("Sign out").doesNotContain("Already have an account?");
	}

	@Test
	void aCodeAndGoogleAndTheyAreIn() throws Exception {
		phone.open("/join").submit("/join", "code", weddingCode());
		phone.google(INTERNET, "g1", "james@example.com", true, "James");
		assertThat(phone.path).isEqualTo("/weddings/" + wedding);
	}

	@Test
	void theyStaySignedInAfterTheServerRestarts() throws Exception {
		joinByEmail(phone, "sofia@example.com", "Sofia");
		phone.serverRestarts();
		phone.open("/");
		assertThat(phone.open("/login").path).isEqualTo("/weddings/" + wedding);
		var cookie = phone.cookies.get(SIGN_IN);
		assertThat(cookie.getMaxAge()).isEqualTo(400 * 24 * 3600);
		assertThat(cookie.isHttpOnly()).isTrue();
		assertThat(cookie.getSecure()).isTrue();
		assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
		assertThat(jdbc.sql("select token_hash from sign_in").query(String.class).single())
				.isNotEqualTo(cookie.getValue());
	}

	@Test
	void aPageLeftOpenStillSavesAfterTheServerRestarts() throws Exception {
		phone.google(INTERNET, "p", PLANNER_EMAIL, true, "Planner");
		assertThat(phone.path).isEqualTo("/planner");
		phone.serverRestarts();
		phone.submit("/planner/weddings", "name", "Written before the restart");
		assertThat(phone.status).as(phone.path).isEqualTo(200);
		assertThat(phone.page).contains("Written before the restart");
	}

	@Test
	void aFormWithoutThePagesOwnTokenIsRefused() throws Exception {
		phone.google(INTERNET, "p", PLANNER_EMAIL, true, "Planner");
		phone.page = "";
		assertThat(phone.submit("/planner/weddings", "name", "Forged").status).isEqualTo(403);
		phone.page = "name=\"_csrf\" value=\"made-up\"";
		assertThat(phone.submit("/planner/weddings", "name", "Forged").status).isEqualTo(403);
		assertThat(count("wedding")).isEqualTo(1);
	}

	@Test
	void signingBackInWithEitherWayOpensTheSameAccount() throws Exception {
		joinByEmail(phone, "sofia@example.com", "Sofia");
		phone.submit("/logout");
		assertThat(phone.cookies).doesNotContainKey(SIGN_IN);
		assertThat(phone.open("/weddings/" + wedding).path).isEqualTo("/login");

		phone.google(INTERNET, "g1", "Sofia@example.com", true, "Sofia R");
		assertThat(phone.path).isEqualTo("/weddings/" + wedding);
		phone.submit("/logout");

		phone.open("/login").submit("/login/email", "email", "SOFIA@example.com");
		phone.submit("/login/code", "code", INTERNET.waitForMail(2).code());
		assertThat(phone.path).isEqualTo("/weddings/" + wedding);
		assertThat(count("person")).isEqualTo(1);
	}

	@Test
	void anOldSignInCookieIsUselessAfterSigningOut() throws Exception {
		joinByEmail(phone, "sofia@example.com", "Sofia");
		var stolen = phone.cookies.get(SIGN_IN);
		phone.submit("/logout");
		var thief = browser();
		thief.cookies.put(SIGN_IN, stolen);
		assertThat(thief.open("/weddings/" + wedding).path).isEqualTo("/login");
	}

	@Test
	void signOutEverywhereEndsEveryDeviceButNobodyElses() throws Exception {
		joinByEmail(phone, "sofia@example.com", "Sofia");
		var lostTablet = browser().google(INTERNET, "g1", "sofia@example.com", true, "Sofia");
		var james = joinByEmail(browser(), "james@example.com", "James");
		assertThat(lostTablet.path).isEqualTo("/weddings/" + wedding);
		phone.submit("/sign-out-everywhere");
		assertThat(phone.open("/weddings/" + wedding).path).isEqualTo("/login");
		assertThat(lostTablet.open("/weddings/" + wedding).path).isEqualTo("/login");
		assertThat(james.open("/weddings/" + wedding).path).isEqualTo("/weddings/" + wedding);
	}

	@Test
	void thePlannersSideOnlyOpensThroughGoogle() throws Exception {
		phone.open("/login").submit("/login/email", "email", PLANNER_EMAIL.toUpperCase());
		assertThat(phone.path).startsWith("https://accounts.google.com");
		phone.backFromGoogle(INTERNET, "p", PLANNER_EMAIL, true, "Planner");
		assertThat(phone.path).isEqualTo("/planner");

		assertThat(accounts.withConfirmedEmail(PLANNER_EMAIL, null).isAdmin()).isFalse();
		assertThat(browser().google(INTERNET, "x", "other@example.com", true, "Other").open("/planner").status)
				.isEqualTo(403);
	}

	@Test
	void onlyAGoogleAccountWithAConfirmedEmailGetsIn() throws Exception {
		phone.google(INTERNET, "1", PLANNER_EMAIL, false, "Fake");
		assertThat(phone.page).contains("That sign-in didn't work");
		for (Boolean verified : new Boolean[] { false, null }) {
			assertThatThrownBy(() -> accounts.withGoogle(providerUser(GOOGLE, "1", PLANNER_EMAIL, verified, "Fake")))
					.isInstanceOf(OAuth2AuthenticationException.class);
		}
		var elsewhere = providerUser("https://login.example.com", "1", PLANNER_EMAIL, true, "Fake");
		assertThatThrownBy(() -> accounts.withGoogle(elsewhere)).isInstanceOf(OAuth2AuthenticationException.class);
		assertThat(count("person")).isZero();
	}

	@Test
	void aNewEmailAtGoogleKeepsTheAccountButNeverTakesSomeoneElses() {
		var first = accounts.withGoogle(providerUser(GOOGLE, "7", "old@example.com", true, "Sofia"));
		var second = accounts.withGoogle(providerUser(GOOGLE, "7", "new@example.com", true, null));
		assertThat(second.personId()).isEqualTo(first.personId());
		assertThat(jdbc.sql("select email || ' ' || name from person").query(String.class).single())
				.isEqualTo("new@example.com new@example.com");

		var james = accounts.withConfirmedEmail("james@example.com", "James");
		var third = accounts.withGoogle(providerUser(GOOGLE, "7", "james@example.com", true, "Sofia"));
		assertThat(third.personId()).isEqualTo(first.personId()).isNotEqualTo(james.personId());
	}

	@Test
	void aStrangersEmailGetsNothingAndThePageDoesNotSaySo() throws Exception {
		accounts.withConfirmedEmail("sofia@example.com", "Sofia");
		phone.open("/login").submit("/login/email", "email", "stranger@example.com");
		String stranger = phone.page.replace("stranger@", "x@").replaceAll("_csrf.*", "");
		var known = browser().open("/login").submit("/login/email", "email", "sofia@example.com");
		assertThat(known.page.replace("sofia@", "x@").replaceAll("_csrf.*", "")).isEqualTo(stranger);
		INTERNET.waitForMail(1);
		Thread.sleep(200);
		assertThat(INTERNET.mails()).singleElement().satisfies(m -> assertThat(m.to()).isEqualTo("sofia@example.com"));
	}

	@Test
	void guessingAnEmailCodeRunsOutOfTries() throws Exception {
		accounts.withConfirmedEmail("sofia@example.com", "Sofia");
		phone.open("/login").submit("/login/email", "email", "sofia@example.com");
		String right = INTERNET.waitForMail(1).code();
		String wrong = right.equals("111111") ? "222222" : "111111";
		for (int i = 0; i < 4; i++) {
			assertThat(phone.submit("/login/code", "code", wrong).page).contains("didn't match");
		}
		assertThat(phone.submit("/login/code", "code", wrong).page).contains("doesn't work anymore");
		assertThat(phone.submit("/login/code", "code", right).page).contains("doesn't work anymore");
		assertThat(phone.cookies).doesNotContainKey(SIGN_IN);
	}

	@Test
	void aRushOfGuessesStillOnlyGetsFiveTries() throws Exception {
		accounts.withConfirmedEmail("sofia@example.com", "Sofia");
		UUID id = codes.send("sofia@example.com", null, false).orElseThrow();
		String right = INTERNET.waitForMail(1).code();
		String wrong = right.equals("111111") ? "222222" : "111111";
		try (var pool = Executors.newFixedThreadPool(16)) {
			pool.invokeAll(IntStream.range(0, 40).<Callable<Object>>mapToObj(i -> () -> codes.signIn(id, wrong)).toList());
		}
		assertThat(jdbc.sql("select tries from email_code").query(Integer.class).single()).isEqualTo(5);
		assertThat(codes.signIn(id, right)).isEmpty();
	}

	@Test
	void anEmailCodeWorksOnceAndNotForLong() throws Exception {
		accounts.withConfirmedEmail("sofia@example.com", "Sofia");
		UUID id = codes.send("sofia@example.com", null, false).orElseThrow();
		String code = INTERNET.waitForMail(1).code();
		List<PortalUser> winners;
		try (var pool = Executors.newFixedThreadPool(4)) {
			winners = pool.invokeAll(IntStream.range(0, 4).<Callable<Optional<PortalUser>>>mapToObj(
					i -> () -> codes.signIn(id, code)).toList()).stream().flatMap(f -> f.resultNow().stream()).toList();
		}
		assertThat(winners).hasSize(1);

		UUID late = codes.send("sofia@example.com", null, false).orElseThrow();
		String lateCode = INTERNET.waitForMail(2).code();
		jdbc.sql("update email_code set expires_at = now() - interval '1 second'").update();
		assertThat(codes.signIn(late, lateCode)).isEmpty();
	}

	@Test
	void oneAddressCannotBeFloodedWithCodes() throws Exception {
		accounts.withConfirmedEmail("sofia@example.com", "Sofia");
		for (int i = 0; i < 6; i++) {
			phone.open("/login").submit("/login/email", "email", "sofia@example.com");
			assertThat(phone.path).isEqualTo("/login/code");
		}
		assertThat(phone.open("/login").submit("/login/email", "email", "Sofia@example.com").page)
				.contains("That's a lot of codes");
		INTERNET.waitForMail(6);
		Thread.sleep(200);
		assertThat(INTERNET.mails()).hasSize(6);
	}

	@Test
	void aLimitEndsWithItsWindowAndOnlyAffectsThatPerson() {
		for (int i = 0; i < 3; i++) {
			assertThat(limits.allow("test", "sofia", 3, Duration.ofHours(1))).isTrue();
		}
		assertThat(limits.allow("test", "sofia", 3, Duration.ofHours(1))).isFalse();
		assertThat(limits.allow("test", "james", 3, Duration.ofHours(1))).isTrue();
		jdbc.sql("update attempt set at = at - interval '61 minutes'").update();
		assertThat(limits.allow("test", "sofia", 3, Duration.ofHours(1))).isTrue();
	}

	@Test
	void theCodeFromOnePhoneDoesNotWorkOnAnother() throws Exception {
		accounts.withConfirmedEmail("sofia@example.com", "Sofia");
		phone.open("/login").submit("/login/email", "email", "sofia@example.com");
		String code = INTERNET.waitForMail(1).code();
		var thief = browser().open("/login");
		assertThat(thief.submit("/login/code", "code", code).path).isEqualTo("/login");
		assertThat(thief.cookies).doesNotContainKey(SIGN_IN);
	}

	@Test
	void whenTheEmailServiceIsDownThePageStillWorks() throws Exception {
		accounts.withConfirmedEmail("sofia@example.com", "Sofia");
		INTERNET.emailStatus = 500;
		phone.open("/login").submit("/login/email", "email", "sofia@example.com");
		assertThat(phone.path).isEqualTo("/login/code");
		for (int i = 0; i < 400 && INTERNET.refused == 0; i++) {
			Thread.sleep(25);
		}
		assertThat(INTERNET.refused).isEqualTo(1);
		INTERNET.emailStatus = 200;
		phone.submit("/login/email", "email", "sofia@example.com");
		phone.submit("/login/code", "code", INTERNET.waitForMail(1).code());
		assertThat(phone.cookies).containsKey(SIGN_IN);
	}

	@Test
	void someoneWhoLeavesTheirPhoneHalfwayIsToldToStartOverNotLeftWaiting() throws Exception {
		phone.open("/join").submit("/join", "code", weddingCode());
		assertThat(phone.path).isEqualTo("/join/account");
		assertThat(phone.page).contains("name=\"joining\" value=\"true\"");
		phone.serverRestarts();
		phone.submit("/login/email", "email", "sofia@example.com", "name", "Sofia", "joining", "true");
		assertThat(phone.path).isEqualTo("/join");
		assertThat(phone.page).contains("type your code one more time");
		assertThat(INTERNET.mails()).isEmpty();

		phone.submit("/join", "code", weddingCode());
		phone.submit("/login/email", "email", "sofia@example.com", "name", "Sofia", "joining", "true");
		phone.submit("/login/code", "code", INTERNET.waitForMail(1).code());
		assertThat(phone.path).isEqualTo("/weddings/" + wedding);
	}

	@Test
	void aWeddingCodeThatFillsUpWhileTheySignUpSaysSo() throws Exception {
		phone.open("/join").submit("/join", "code", weddingCode());
		var tablet = browser().open("/join").submit("/join", "code", weddingCode());
		member("Sofia", wedding);
		member("James", wedding);
		phone.google(INTERNET, "late", "late@example.com", true, "Late");
		assertThat(phone.page).contains("already been used by two people");
		tablet.submit("/login/email", "email", "later@example.com", "name", "Later", "joining", "true");
		assertThat(tablet.page).contains("already been used by two people");
		assertThat(count("membership")).isEqualTo(2);
	}
}
