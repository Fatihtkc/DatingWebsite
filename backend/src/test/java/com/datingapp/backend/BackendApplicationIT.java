package com.datingapp.backend;

import com.datingapp.backend.support.MySqlIntegrationTest;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The whole application starts on an empty MySQL: Flyway creates the schema from the migrations and
 * Hibernate's ddl-auto=validate confirms that it matches every entity. If an entity changes without a
 * matching migration, this test fails. Needs Docker (`./mvnw verify`).
 */
@MySqlIntegrationTest
class BackendApplicationIT{

	@Autowired
	private Flyway flyway;

	@Test
	void contextLoadsOnASchemaBuiltByFlyway(){
		MigrationInfo current = flyway.info().current();

		assertThat(current).isNotNull();
		// The newest migration; keep in step with FlywayBaselineIT.LATEST.
		assertThat(current.getVersion().getVersion()).isEqualTo("21");
		assertThat(flyway.info().applied())
			.allSatisfy(migration -> assertThat(migration.getState()).isEqualTo(MigrationState.SUCCESS));
		assertThat(flyway.info().pending()).isEmpty();
	}
}
