package com.rylanhurley.weddingportal.note;

import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.wedding.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The planner's own notes. No client page may use this class. */
@Service
public class PrivateNoteService {

	private final JdbcClient jdbc;

	PrivateNoteService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<PrivateNote> of(UUID weddingId) {
		return jdbc.sql("select id, body from private_note where wedding_id = :wedding order by updated_at desc")
				.param("wedding", weddingId).query(PrivateNote.class).list();
	}

	public void add(UUID weddingId, String body) {
		jdbc.sql("insert into private_note (id, wedding_id, body) values (:id, :wedding, :body)")
				.param("id", UUID.randomUUID()).param("wedding", weddingId).param("body", body.strip()).update();
	}

	public void change(UUID weddingId, UUID noteId, String body) {
		mustChangeOne(jdbc.sql("""
				update private_note set body = :body, updated_at = now() where id = :id and wedding_id = :wedding
				""").param("body", body.strip()).param("id", noteId).param("wedding", weddingId).update());
	}

	public void delete(UUID weddingId, UUID noteId) {
		mustChangeOne(jdbc.sql("delete from private_note where id = :id and wedding_id = :wedding")
				.param("id", noteId).param("wedding", weddingId).update());
	}

	private static void mustChangeOne(int rows) {
		if (rows != 1) {
			throw new NotFoundException();
		}
	}
}
