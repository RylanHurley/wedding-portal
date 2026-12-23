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
		JOINED, WRONG_CODE, CODE_USED_UP, LOCKED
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

	/** The code lets the couple straight in, and switches off once they both are. */
	public JoinResult join(UUID personId, String typedCode) {
		if (attempts.isLocked(personId)) {
			return JoinResult.LOCKED;
		}
		Optional<Wedding> wedding = weddings.findByJoinCode(JoinCode.clean(typedCode));
		if (wedding.isEmpty()) {
			attempts.recordMiss(personId);
			return JoinResult.WRONG_CODE;
		}
		return takeSpot(personId, wedding.get().getId()) ? JoinResult.JOINED : JoinResult.CODE_USED_UP;
	}

	/** Takes the wedding's row first, so two people joining at once can't share the last spot. */
	private boolean takeSpot(UUID personId, UUID weddingId) {
		int openSpots = jdbc.sql("select open_spots from wedding where id = :wedding for update")
				.param("wedding", weddingId).query(Integer.class).single();
		if (memberships.findByPersonIdAndWeddingId(personId, weddingId).isPresent()) {
			return true;
		}
		if (openSpots == 0) {
			return false;
		}
		jdbc.sql("insert into membership (id, wedding_id, person_id) values (:id, :wedding, :person)")
				.param("id", UUID.randomUUID()).param("wedding", weddingId).param("person", personId).update();
		jdbc.sql("update wedding set open_spots = open_spots - 1 where id = :wedding")
				.param("wedding", weddingId).update();
		return true;
	}

	public List<Membership> memberships(UUID personId) {
		return memberships.findByPersonIdOrderByWeddingWeddingDate(personId);
	}

	/** The check behind every wedding page: this person is in this wedding, right now. */
	public Membership requireMember(UUID personId, UUID weddingId) {
		return memberships.findByPersonIdAndWeddingId(personId, weddingId).orElseThrow(NotFoundException::new);
	}
}
