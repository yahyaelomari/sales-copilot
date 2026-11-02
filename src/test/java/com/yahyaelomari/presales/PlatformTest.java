package com.yahyaelomari.presales;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Runs against the real Postgres in Podman: start it first with scripts/db.sh up. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PlatformTest {

	@Autowired
	JdbcTemplate jdbc;

	@LocalServerPort
	int port;

	@Test
	void usesTheTestDatabaseNotTheRealCorpus() {
		assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("copilot_test");
	}

	@Test
	void migrationInstalledPgvector() {
		assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_extension WHERE extname = 'vector'", Integer.class))
			.isEqualTo(1);
	}

	@Test
	void postgresComputesVectorDistance() {
		// Cosine distance: same direction is 0, perpendicular is 1.
		assertThat(jdbc.queryForObject("SELECT '[1,0]'::vector <=> '[1,0]'::vector", Double.class)).isEqualTo(0.0);
		assertThat(jdbc.queryForObject("SELECT '[1,0]'::vector <=> '[0,1]'::vector", Double.class)).isEqualTo(1.0);
	}

	@Test
	void healthEndpointReportsTheAppAndDatabaseUp() throws Exception {
		HttpResponse<String> response;
		try (HttpClient client = HttpClient.newHttpClient()) {
			HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/health")).build();
			response = client.send(request, HttpResponse.BodyHandlers.ofString());
		}

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"status\":\"UP\"").contains("\"database\":\"PostgreSQL\"");
	}

}
