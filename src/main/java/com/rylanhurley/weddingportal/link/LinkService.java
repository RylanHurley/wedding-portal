package com.rylanhurley.weddingportal.link;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import com.rylanhurley.weddingportal.wedding.Role;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class LinkService {

	private final JdbcClient jdbc;

	LinkService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<SharedLink> of(UUID weddingId) {
		return jdbc.sql("select id, title, url, audience from shared_link where wedding_id = :wedding order by title")
				.param("wedding", weddingId).query(SharedLink.class).list();
	}

	public List<SharedLink> visibleTo(Role role, UUID weddingId) {
		return of(weddingId).stream().filter(link -> link.audience().includes(role)).toList();
	}

	/** False if it isn't a normal https address. A javascript: link would run in the client's browser. */
	public boolean add(UUID weddingId, String title, String url, Audience audience) {
		if (!isHttps(url.trim())) {
			return false;
		}
		jdbc.sql("""
				insert into shared_link (id, wedding_id, title, url, audience)
				values (:id, :wedding, :title, :url, :audience)
				""")
				.param("id", UUID.randomUUID()).param("wedding", weddingId).param("title", title.trim())
				.param("url", url.trim()).param("audience", audience.name()).update();
		return true;
	}

	public void delete(UUID weddingId, UUID linkId) {
		int rows = jdbc.sql("delete from shared_link where id = :id and wedding_id = :wedding")
				.param("id", linkId).param("wedding", weddingId).update();
		if (rows != 1) {
			throw new NotFoundException();
		}
	}

	private static boolean isHttps(String url) {
		try {
			URI uri = new URI(url);
			return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
		}
		catch (URISyntaxException e) {
			return false;
		}
	}
}
