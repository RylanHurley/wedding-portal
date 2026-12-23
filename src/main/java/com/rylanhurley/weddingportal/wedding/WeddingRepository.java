package com.rylanhurley.weddingportal.wedding;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface WeddingRepository extends JpaRepository<Wedding, UUID> {

	Optional<Wedding> findByJoinCode(String joinCode);

	@Modifying
	@Query("update Wedding w set w.openSpots = w.openSpots + 1 where w.id = :id")
	int addOpenSpot(UUID id);

	@Query("""
			select new com.rylanhurley.weddingportal.wedding.WeddingSummary(w.id, w.name, w.weddingDate,
				count(m))
			from Wedding w left join Membership m on m.wedding = w
			group by w.id, w.name, w.weddingDate
			order by w.weddingDate nulls last, w.name
			""")
	List<WeddingSummary> summaries();
}
