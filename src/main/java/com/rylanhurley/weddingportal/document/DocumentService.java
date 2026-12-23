package com.rylanhurley.weddingportal.document;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import com.rylanhurley.weddingportal.wedding.Role;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class DocumentService {

	private static final String SELECT = """
			select d.id, d.wedding_id, d.title, d.draft, d.audience, d.needs_agreement,
				v.number as version, v.body, v.published_at at time zone :zone as published_at
			from document d
			left join lateral (
				select number, body, published_at from document_version
				where document_id = d.id order by number desc limit 1) v on true
			where d.wedding_id = :wedding
			""";

	private final JdbcClient jdbc;
	private final String zone;

	DocumentService(JdbcClient jdbc, PortalProperties portal) {
		this.jdbc = jdbc;
		this.zone = portal.timeZone().getId();
	}

	// Planner

	public List<Document> of(UUID weddingId) {
		return jdbc.sql(SELECT + " order by d.title").param("wedding", weddingId).param("zone", zone).query(Document.class).list();
	}

	public Document get(UUID weddingId, UUID documentId) {
		return jdbc.sql(SELECT + " and d.id = :id").param("wedding", weddingId).param("id", documentId)
				.param("zone", zone).query(Document.class).optional().orElseThrow(NotFoundException::new);
	}

	/** A new document is a draft, so nobody but the planner sees it until she publishes. */
	public UUID create(UUID weddingId, String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				insert into document (id, wedding_id, title, draft, audience, needs_agreement)
				values (:id, :wedding, :title, '', 'COUPLE', false)
				""").param("id", id).param("wedding", weddingId).param("title", title.trim()).update();
		return id;
	}

	public void changeSettings(UUID weddingId, UUID documentId, String title, Audience audience,
			boolean needsAgreement) {
		mustChangeOne(jdbc.sql("""
				update document set title = :title, audience = :audience, needs_agreement = :needsAgreement
				where id = :id and wedding_id = :wedding
				""")
				.param("title", title.trim()).param("audience", audience.name()).param("needsAgreement", needsAgreement)
				.param("id", documentId).param("wedding", weddingId).update());
	}

	/** Clients keep seeing the last published version. */
	public void saveDraft(UUID weddingId, UUID documentId, String text) {
		setDraft(weddingId, documentId, text);
	}

	public void discardDraft(UUID weddingId, UUID documentId) {
		if (!get(weddingId, documentId).isPublished()) {
			throw new NotFoundException();
		}
		setDraft(weddingId, documentId, null);
	}

	public void publish(UUID weddingId, UUID documentId, String text) {
		setDraft(weddingId, documentId, null); // also locks the row, so two publishes cannot take the same number
		jdbc.sql("""
				insert into document_version (document_id, number, body)
				select :id, coalesce(max(number), 0) + 1, :body from document_version where document_id = :id
				""").param("id", documentId).param("body", text).update();
	}

	/** False if someone has agreed to it. Those records stay, so the planner can hide it instead. */
	public boolean delete(UUID weddingId, UUID documentId) {
		get(weddingId, documentId);
		if (!agreements(documentId).isEmpty()) {
			return false;
		}
		jdbc.sql("delete from document where id = :id").param("id", documentId).update();
		return true;
	}

	public List<Agreement> agreements(UUID documentId) {
		return jdbc.sql("""
				select a.person_id, a.number, a.typed_name, p.email, a.agreed_at at time zone :zone as agreed_at
				from agreement a join person p on p.id = a.person_id
				where a.document_id = :id order by a.number desc, a.agreed_at
				""").param("id", documentId).param("zone", zone).query(Agreement.class).list();
	}

	// Clients

	public List<Document> visibleTo(Role role, UUID weddingId) {
		return of(weddingId).stream().filter(document -> canSee(role, document)).toList();
	}

	public Document visibleTo(Role role, UUID weddingId, UUID documentId) {
		Document document = get(weddingId, documentId);
		if (!canSee(role, document)) {
			throw new NotFoundException();
		}
		return document;
	}

	/** This person's agreement to the version clients see now. An older version's agreement doesn't count. */
	public Optional<Agreement> agreement(Document document, UUID personId) {
		return agreements(document.id()).stream()
				.filter(a -> a.personId().equals(personId) && a.number() == document.version()).findFirst();
	}

	/** False if a newer version came out while they were reading, so nobody agrees to text they didn't see. */
	public boolean agree(Role role, UUID weddingId, UUID documentId, int version, UUID personId, String typedName) {
		jdbc.sql("select id from document where id = :id for update").param("id", documentId).query(UUID.class).list();
		Document document = visibleTo(role, weddingId, documentId);
		if (role != Role.COUPLE || !document.needsAgreement()) {
			throw new NotFoundException();
		}
		if (document.version() != version) {
			return false;
		}
		jdbc.sql("""
				insert into agreement (document_id, number, person_id, typed_name)
				values (:document, :number, :person, :name) on conflict do nothing
				""")
				.param("document", documentId).param("number", version).param("person", personId)
				.param("name", typedName.trim()).update();
		return true;
	}

	private static boolean canSee(Role role, Document document) {
		return document.isPublished() && document.audience().includes(role);
	}

	private void setDraft(UUID weddingId, UUID documentId, String text) {
		mustChangeOne(jdbc.sql("update document set draft = :draft where id = :id and wedding_id = :wedding")
				.param("draft", text).param("id", documentId).param("wedding", weddingId).update());
	}

	private static void mustChangeOne(int rows) {
		if (rows != 1) {
			throw new NotFoundException();
		}
	}
}
