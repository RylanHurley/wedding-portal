package localdev;

import com.rylanhurley.weddingportal.WeddingPortalApplication;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.boot.SpringApplication;

/**
 * Try the portal on your own computer with made-up people: ./mvnw spring-boot:test-run
 * This is test code, so it is never part of the real site. Its data is thrown away when it stops.
 */
public class LocalPortal {

	public static void main(String[] args) throws Exception {
		EmbeddedPostgres database = EmbeddedPostgres.start();
		String port = System.getenv().getOrDefault("PORT", "8080");
		SpringApplication.from(WeddingPortalApplication::main).with(LocalSignIn.class).run(
				"--server.address=127.0.0.1",
				"--server.servlet.session.cookie.secure=false",
				"--spring.datasource.url=" + database.getJdbcUrl("postgres", "postgres"),
				"--spring.datasource.username=postgres",
				"--spring.datasource.password=postgres",
				"--spring.security.oauth2.client.registration.google.client-id=local",
				"--spring.security.oauth2.client.registration.google.client-secret=local",
				"--portal.email.api=http://127.0.0.1:" + port + "/dev-login/mail",
				"--portal.email.api-key=local",
				"--portal.email.from=Local portal <local@example.com>",
				"--portal.admin-email=" + LocalSignIn.PLANNER_EMAIL);
	}
}
