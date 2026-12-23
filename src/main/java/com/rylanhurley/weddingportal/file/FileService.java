package com.rylanhurley.weddingportal.file;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.PortalProperties;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.NotFoundException;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.support.SqlBinaryValue;
import org.springframework.stereotype.Service;

@Service
public class FileService {

	public static final long MAX_BYTES = 25L * 1024 * 1024;

	private static final String SELECT = """
			select id, name, content_type, size, audience, uploaded_at at time zone :zone as uploaded_at
			from shared_file where wedding_id = :wedding
			""";

	private final JdbcClient jdbc;
	private final BigFiles bigFiles;
	private final String zone;

	FileService(JdbcClient jdbc, BigFiles bigFiles, PortalProperties portal) {
		this.jdbc = jdbc;
		this.bigFiles = bigFiles;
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
	public UUID add(UUID weddingId, String name, Resource content) throws IOException {
		UUID id = UUID.randomUUID();
		store("""
				insert into shared_file (id, wedding_id, name, content_type, size, content, audience)
				values (:id, :wedding, :name, :type, :size, :content, 'PLANNER')
				""", weddingId, id, name, content);
		return id;
	}

	/** Same place, same audience, new contents. */
	public void replace(UUID weddingId, UUID fileId, String name, Resource content) throws IOException {
		mustChangeOne(store("""
				update shared_file set name = :name, content_type = :type, size = :size, content = :content,
					uploaded_at = now()
				where id = :id and wedding_id = :wedding
				""", weddingId, fileId, name, content));
	}

	/** Goes from the disk to the database in pieces, so the whole file is never in memory. */
	private int store(String sql, UUID weddingId, UUID fileId, String name, Resource content) throws IOException {
		return bigFiles.inTurn(() -> {
			String type;
			try (var start = content.getInputStream()) {
				type = FileType.of(start.readNBytes(FileType.BYTES_NEEDED));
			}
			long size = content.contentLength();
			try (var stream = content.getInputStream()) {
				return jdbc.sql(sql).param("id", fileId).param("wedding", weddingId).param("name", cleanName(name))
						.param("type", type).param("size", size).param("content", new SqlBinaryValue(stream, size))
						.update();
			}
		});
	}

	public void share(UUID weddingId, UUID fileId, Audience audience) {
		mustChangeOne(jdbc.sql("update shared_file set audience = :audience where id = :id and wedding_id = :wedding")
				.param("audience", audience.name()).param("id", fileId).param("wedding", weddingId).update());
	}

	public void delete(UUID weddingId, UUID fileId) {
		mustChangeOne(jdbc.sql("delete from shared_file where id = :id and wedding_id = :wedding")
				.param("id", fileId).param("wedding", weddingId).update());
	}

	public List<SharedFile> forCouple(UUID weddingId) {
		return of(weddingId).stream().filter(file -> file.audience() == Audience.COUPLE).toList();
	}

	public SharedFile forCouple(UUID weddingId, UUID fileId) {
		SharedFile file = get(weddingId, fileId);
		if (file.audience() != Audience.COUPLE) {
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
