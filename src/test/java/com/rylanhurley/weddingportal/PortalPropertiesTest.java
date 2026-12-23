package com.rylanhurley.weddingportal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class PortalPropertiesTest {

	@Configuration
	@EnableConfigurationProperties(PortalProperties.class)
	static class Settings {
	}

	private final ApplicationContextRunner app = new ApplicationContextRunner().withUserConfiguration(Settings.class);

	@Test
	void theAppRefusesToStartWithoutARealAdminEmail() {
		app.run(context -> assertThat(context).hasFailed());
		app.withPropertyValues("portal.admin-email=").run(context -> assertThat(context).hasFailed());
		app.withPropertyValues("portal.admin-email=not-an-email").run(context -> assertThat(context).hasFailed());
		app.withPropertyValues("portal.admin-email=planner@example.com")
				.run(context -> assertThat(context).hasNotFailed());
	}
}
