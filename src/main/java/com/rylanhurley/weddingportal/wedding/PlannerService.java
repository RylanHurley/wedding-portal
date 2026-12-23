package com.rylanhurley.weddingportal.wedding;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.rylanhurley.weddingportal.task.ChecklistService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everything only the planner can do. */
@Service
@Transactional
public class PlannerService {

	private final WeddingRepository weddings;
	private final MembershipRepository memberships;
	private final ChecklistService checklist;

	PlannerService(WeddingRepository weddings, MembershipRepository memberships, ChecklistService checklist) {
		this.weddings = weddings;
		this.memberships = memberships;
		this.checklist = checklist;
	}

	public List<WeddingSummary> weddings() {
		return weddings.summaries();
	}

	/** Every wedding starts with the same checklist. */
	public Wedding create(String name, LocalDate date) {
		Wedding wedding = weddings.saveAndFlush(new Wedding(name.trim(), date));
		checklist.start(wedding.getId(), date);
		return wedding;
	}

	public Wedding wedding(UUID weddingId) {
		return weddings.findById(weddingId).orElseThrow(NotFoundException::new);
	}

	public void change(UUID weddingId, String name, LocalDate date, String place) {
		Wedding wedding = wedding(weddingId);
		boolean moved = !Objects.equals(wedding.getWeddingDate(), date);
		wedding.change(name.trim(), date, place == null || place.isBlank() ? null : place.trim());
		if (moved) {
			checklist.move(weddingId, date);
		}
	}

	public List<Membership> people(UUID weddingId) {
		return memberships.findByWeddingIdOrderByPersonName(weddingId);
	}

	/** The old code stops working. People who already joined stay. */
	public void replaceJoinCode(UUID weddingId) {
		wedding(weddingId).replaceJoinCode();
	}

	/** For example, when someone joined with the wrong email first. */
	public void letOneMoreIn(UUID weddingId) {
		if (weddings.addOpenSpot(weddingId) != 1) {
			throw new NotFoundException();
		}
	}

	/** The code changes too, so they can't walk back in with the old one. */
	public void remove(UUID weddingId, UUID membershipId) {
		memberships.delete(memberships.findByIdAndWeddingId(membershipId, weddingId).orElseThrow(NotFoundException::new));
		replaceJoinCode(weddingId);
	}
}
