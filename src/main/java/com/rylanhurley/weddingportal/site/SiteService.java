package com.rylanhurley.weddingportal.site;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import com.rylanhurley.weddingportal.file.BigFiles;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The planner's public website. Pages use the business name as {@code @site.name()}. */
@Service("site")
public class SiteService {

	private final JdbcClient jdbc;
	private final BigFiles bigFiles;

	SiteService(JdbcClient jdbc, BigFiles bigFiles) {
		this.jdbc = jdbc;
		this.bigFiles = bigFiles;
	}

	public Site get() {
		return jdbc.sql("""
				select name, tagline, about, email, phone, instagram, facebook, tiktok, photo_version from site
				""").query(Site.class).single();
	}

	public String name() {
		return get().name();
	}

	/** Everything but the photo. */
	public void save(Site site) {
		jdbc.sql("""
				update site set name = :name, tagline = :tagline, about = :about, email = :email, phone = :phone,
					instagram = :instagram, facebook = :facebook, tiktok = :tiktok
				""")
				.param("name", site.name()).param("tagline", site.tagline()).param("about", site.about())
				.param("email", site.email()).param("phone", site.phone()).param("instagram", site.instagram())
				.param("facebook", site.facebook()).param("tiktok", site.tiktok()).update();
	}

	public Optional<byte[]> photo() {
		return jdbc.sql("select photo from site where photo is not null").query(byte[].class).optional();
	}

	/** False if it isn't a photo. The new version makes phones that kept the old one fetch it again. */
	public boolean changePhoto(Resource original) throws IOException {
		Optional<byte[]> photo = bigFiles.inTurn(() -> Photo.forTheWeb(original.getContentAsByteArray()));
		photo.ifPresent(bytes -> jdbc.sql("update site set photo = :photo, photo_version = :version")
				.param("photo", bytes).param("version", UUID.randomUUID().toString().substring(0, 8)).update());
		return photo.isPresent();
	}

	public void removePhoto() {
		jdbc.sql("update site set photo = null, photo_version = ''").update();
	}
}
