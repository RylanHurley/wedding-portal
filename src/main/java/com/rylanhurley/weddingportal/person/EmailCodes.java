package com.rylanhurley.weddingportal.person;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.rylanhurley.weddingportal.site.SiteService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Signs someone in by sending six digits to their email. They work once, for ten minutes, with five tries. */
@Service
public class EmailCodes {

	static final int MINUTES = 10;
	static final int TRIES = 5;

	private final JdbcClient jdbc;
	private final EmailSender email;
	private final AccountService accounts;
	private final Limits limits;
	private final SiteService site;

	EmailCodes(JdbcClient jdbc, EmailSender email, AccountService accounts, Limits limits, SiteService site) {
		this.jdbc = jdbc;
		this.email = email;
		this.accounts = accounts;
		this.limits = limits;
		this.site = site;
	}

	/**
	 * Empty if this address was sent too many already. Nothing is really sent unless they have an account or a
	 * wedding code, so a bot can't use up the emails. The page looks the same either way.
	 */
	public Optional<UUID> send(String address, String name, boolean hasWeddingCode) {
		if (!limits.allow("send code", address.toLowerCase(), 6, Duration.ofHours(1))
				|| !limits.allow("send code today", address.toLowerCase(), 12, Duration.ofDays(1))) {
			return Optional.empty();
		}
		UUID id = UUID.randomUUID();
		String code = Secrets.sixDigits();
		boolean send = hasWeddingCode || accounts.exists(address);
		jdbc.sql("delete from email_code where expires_at < now()").update();
		jdbc.sql("""
				insert into email_code (id, email, name, code_hash, sent, expires_at)
				values (:id, :email, :name, :hash, :sent, now() + make_interval(mins => :minutes))
				""")
				.param("id", id).param("email", address).param("name", name).param("hash", Secrets.hash(id + code))
				.param("sent", send).param("minutes", MINUTES).update();
		if (send) {
			email.send(address, code + " is your sign-in code", """
					Your sign-in code is %s

					It works for %d minutes. Type it on the page where you asked for it, and don't share it with \
					anyone. Your planner will never ask for it.

					If you didn't ask for this, you can ignore it.

					%s
					""".formatted(code, MINUTES, site.name()));
		}
		return Optional.of(id);
	}

	/** Uses up a try before looking at the answer, so guesses sent at the same moment all count. */
	public Optional<PortalUser> signIn(UUID id, String typed) {
		record Sent(String email, String name, String codeHash) {
		}
		Optional<Sent> sent = jdbc.sql("""
				update email_code set tries = tries + 1
				where id = :id and sent and tries < :tries and expires_at > now()
				returning email, name, code_hash
				""").param("id", id).param("tries", TRIES).query(Sent.class).optional();
		return sent
				.filter(s -> limits.allow("guess code", s.email().toLowerCase(), 20, Duration.ofDays(1)))
				.filter(s -> Secrets.matches(id + typed.replaceAll("\\D", ""), s.codeHash()))
				.filter(s -> jdbc.sql("delete from email_code where id = :id").param("id", id).update() == 1)
				.map(s -> accounts.withConfirmedEmail(s.email(), s.name()));
	}

	/** False once it's too old, used, or out of tries, so the page can offer a new one. */
	public boolean stillWorks(UUID id) {
		return jdbc.sql("select count(*) from email_code where id = :id and tries < :tries and expires_at > now()")
				.param("id", id).param("tries", TRIES).query(Long.class).single() == 1;
	}
}
