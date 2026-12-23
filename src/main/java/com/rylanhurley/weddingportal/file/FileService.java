package com.rylanhurley.weddingportal.file;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import com.rylanhurley.weddingportal.wedding.Role;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class FileService {

	public static final long MAX_BYTES = 25L * 1024 * 1024;

	private static final String SELECT = """
			select id, name, content_type, size, audience, uploaded_at at time zone :zone as uploaded_at
			from shared_file where wedding_id = :wedding
			""";

	private final JdbcClient jdbc;
	private final String zone;

	FileService(JdbcClient jdbc, PortalProperties portal) {
		this.jdbc = jdbc;
		this.zone = portal.timeZone().getId();
	}

	public List<SharedFile> of(UUID weddingId) {
		return jdbc.sql(SELECT + " order by name").param("zone", zone).param("wedding", weddingId)
				.query(SharedFile.class).list();
	}

	public SharedFile get(UUID weddingId, UUID fileId) {
		return jdbc.sql(SELECT + " and id = :id").param("zone", zone).param("wedding", weddingId).param("id", fileId)
				.query(SharedFile.class).optional().orElseThrow(NotFoundException::new);
	}

	/** Fails partway if the file is replaced while it is being read, so nobody gets half of each version. */
	public InputStream content(UUID weddingId, SharedFile file) {
		return new FileContent(file.size(), skip -> jdbc.sql("""
				select substring(content from :start for :length) from shared_file
				where id = :id and wedding_id = :wedding and uploaded_at at time zone :zone = :version
				""")
				.param("start", skip + 1).param("length", FileContent.PIECE).param("id", file.id())
				.param("wedding", weddingId).param("zone", zone).param("version", file.uploadedAt())
				.query(byte[].class).optional().orElse(null));
	}

	/** Only the planner sees a new file until she picks who it is for. */
	public UUID add(UUID weddingId, String name, byte[] content) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				insert into shared_file (id, wedding_id, name, content_type, size, content, audience)
				values (:id, :wedding, :name, :type, :size, :content, 'PLANNER')
				""")
				.param("id", id).param("wedding", weddingId).param("name", cleanName(name))
				.param("type", FileType.of(content)).param("size", content.length).param("content", content).update();
		return id;
	}

	/** Same place, same audience, new contents. */
	public void replace(UUID weddingId, UUID fileId, String name, byte[] content) {
		mustChangeOne(jdbc.sql("""
				update shared_file set name = :name, content_type = :type, size = :size, content = :content,
					uploaded_at = now()
				where id = :id and wedding_id = :wedding
				""")
				.param("name", cleanName(name)).param("type", FileType.of(content)).param("size", content.length)
				.param("content", content).param("id", fileId).param("wedding", weddingId).update());
	}

	public void share(UUID weddingId, UUID fileId, Audience audience) {
		mustChangeOne(jdbc.sql("update shared_file set audience = :audience where id = :id and wedding_id = :wedding")
				.param("audience", audience.name()).param("id", fileId).param("wedding", weddingId).update());
	}

	public void delete(UUID weddingId, UUID fileId) {
		mustChangeOne(jdbc.sql("delete from shared_file where id = :id and wedding_id = :wedding")
				.param("id", fileId).param("wedding", weddingId).update());
	}

	public List<SharedFile> visibleTo(Role role, UUID weddingId) {
		return of(weddingId).stream().filter(file -> file.audience().includes(role)).toList();
	}

	public SharedFile visibleTo(Role role, UUID weddingId, UUID fileId) {
		SharedFile file = get(weddingId, fileId);
		if (!file.audience().includes(role)) {
			throw new NotFoundException();
		}
		return file;
	}

	/** Some browsers send a whole path. Keep the last part, without control characters. */
	private static String cleanName(String name) {
		String last = name == null ? "" : name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
		String clean = last.replaceAll("\\p{Cntrl}", "").trim();
		if (clean.isEmpty()) {
			return "File";
		}
		return clean.length() > 255 ? clean.substring(clean.length() - 255) : clean;
	}

	private static void mustChangeOne(int rows) {
		if (rows != 1) {
			throw new NotFoundException();
		}
	}
}
