package com.rylanhurley.weddingportal.search;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The planner's search across every wedding. It reads private notes, so no client page may use it. */
@Service
public class SearchService {

	private final JdbcClient jdbc;

	SearchService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<SearchResult> find(String text) {
		if (text.isBlank()) {
			return List.of();
		}
		return jdbc.sql("""
				select found.kind, found.id, found.title, w.id as wedding_id, w.name as wedding_name
				from (
					select 'Wedding' as kind, id, name as title, id as wedding_id, name as words from wedding
					union all
					select 'File', id, name, wedding_id, name from shared_file
					union all
					select 'Link', id, title, wedding_id, title from shared_link
					union all
					select 'Document', d.id, d.title, d.wedding_id, concat_ws(' ', d.title, d.draft,
						(select v.body from document_version v where v.document_id = d.id
							order by v.number desc limit 1))
					from document d
					union all
					select 'Private note', id, left(body, 80), wedding_id, body from private_note
					union all
					select 'To-do', id, title, wedding_id, title from task
				) found
				join wedding w on w.id = found.wedding_id
				where position(lower(:text) in lower(found.words)) > 0
				order by w.wedding_date nulls last, w.name, found.kind, found.title
				limit 100
				""").param("text", text.trim()).query(SearchResult.class).list();
	}
}
