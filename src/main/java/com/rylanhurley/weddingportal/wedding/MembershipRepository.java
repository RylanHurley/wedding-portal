package com.rylanhurley.weddingportal.wedding;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface MembershipRepository extends JpaRepository<Membership, UUID> {

	@EntityGraph(attributePaths = "person")
	List<Membership> findByWeddingIdOrderByPersonName(UUID weddingId);

	@EntityGraph(attributePaths = "wedding")
	List<Membership> findByPersonIdOrderByWeddingWeddingDate(UUID personId);

	@EntityGraph(attributePaths = "wedding")
	Optional<Membership> findByPersonIdAndWeddingId(UUID personId, UUID weddingId);

	Optional<Membership> findByIdAndWeddingId(UUID id, UUID weddingId);
}
