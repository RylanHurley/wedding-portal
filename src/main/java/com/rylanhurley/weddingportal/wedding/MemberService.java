package com.rylanhurley.weddingportal.wedding;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a client can do. Every method starts from who is asking. */
@Service
@Transactional
public class MemberService {

	public enum JoinResult {
		JOINED, WRONG_CODE, LOCKED
	}

	private final WeddingRepository weddings;
	private final MembershipRepository memberships;
	private final JoinAttempts attempts;
	private final JdbcClient jdbc;

	MemberService(WeddingRepository weddings, MembershipRepository memberships, JoinAttempts attempts,
			JdbcClient jdbc) {
		this.weddings = weddings;
		this.memberships = memberships;
		this.attempts = attempts;
		this.jdbc = jdbc;
	}

	/** Joining never gives a role, so a new person can see nothing until the planner lets them in. */
	public JoinResult join(UUID personId, String typedCode) {
		if (attempts.isLocked(personId)) {
			return JoinResult.LOCKED;
		}
		Optional<Wedding> wedding = weddings.findByJoinCode(JoinCode.clean(typedCode));
		if (wedding.isEmpty()) {
			attempts.recordMiss(personId);
			return JoinResult.WRONG_CODE;
		}
		jdbc.sql("""
				insert into membership (id, wedding_id, person_id) values (:id, :wedding, :person)
				on conflict (wedding_id, person_id) do nothing
				""")
				.param("id", UUID.randomUUID())
				.param("wedding", wedding.get().getId())
				.param("person", personId)
				.update();
		return JoinResult.JOINED;
	}

	public List<Membership> memberships(UUID personId) {
		return memberships.findByPersonIdOrderByWeddingWeddingDate(personId);
	}

	/** The check behind every wedding page: a member, with a role, right now. */
	public Membership requireMember(UUID personId, UUID weddingId) {
		return memberships.findByPersonIdAndWeddingId(personId, weddingId)
				.filter(membership -> !membership.isWaiting())
				.orElseThrow(NotFoundException::new);
	}
}
