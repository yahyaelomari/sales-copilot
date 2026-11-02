package com.yahyaelomari.presales.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Goes through real HTTP, the real embedding model and real Postgres. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PassageSearchTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	JsonMapper json;

	@LocalServerPort
	int port;

	private final HttpClient http = HttpClient.newHttpClient();

	@BeforeEach
	void emptyTheStore() {
		this.jdbc.execute("TRUNCATE vector_store");
	}

	@Test
	void findsAPassageByMeaningWithoutSharedWords() throws Exception {
		add("The app securely stores sensitive data.", "domain", "MASVS");
		add("Quarterly revenue grew in the retail division.", "customers", "notes");
		add("The discovery call should uncover the economic buyer.", "playbook", "book");

		List<Map<String, Object>> results = search("q=" + encode("keep card numbers safe on the phone"));

		// The store drops passages with negative similarity, so fewer than 3 can come back.
		assertThat(results.size()).isGreaterThanOrEqualTo(2);
		assertThat(results.getFirst().get("source")).isEqualTo("MASVS");
		assertThat(results.getFirst().get("collection")).isEqualTo("domain");
		double best = ((Number) results.get(0).get("score")).doubleValue();
		double next = ((Number) results.get(1).get("score")).doubleValue();
		assertThat(best).isGreaterThan(next);
	}

	@Test
	void collectionFilterExcludesOtherCollections() throws Exception {
		add("The app securely stores sensitive data.", "domain", "MASVS");
		add("Ostorlab scans mobile applications.", "product", "docs");

		List<Map<String, Object>> results = search("collection=product&q=" + encode("secure data storage"));

		assertThat(results).hasSize(1);
		assertThat(results.getFirst().get("source")).isEqualTo("docs");
	}

	@Test
	void topKLimitsResults() throws Exception {
		add("First passage about storage.", "domain", "a");
		add("Second passage about storage.", "domain", "b");

		assertThat(search("topK=1&q=storage")).hasSize(1);
	}

	@Test
	void rejectsBadInput() throws Exception {
		assertThat(get("q=" + encode("  ")).statusCode()).isEqualTo(400);
		assertThat(get("collection=nope&q=x").statusCode()).isEqualTo(400);
		assertThat(post(Map.of("text", " ", "collection", "domain", "source", "s")).statusCode()).isEqualTo(400);
		assertThat(post(Map.of("text", "t", "collection", "nope", "source", "s")).statusCode()).isEqualTo(400);
		assertThat(post(Map.of("text", "t", "collection", "domain")).statusCode()).isEqualTo(400);
	}

	@Test
	void filterValueCannotInjectIntoTheQuery() throws Exception {
		add("The app securely stores sensitive data.", "domain", "MASVS");

		String hostile = encode("domain\" || $.collection != \"x");

		assertThat(get("collection=" + hostile + "&q=storage").statusCode()).isEqualTo(400);
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class)).isEqualTo(1);
	}

	private void add(String text, String collection, String source) throws Exception {
		assertThat(post(Map.of("text", text, "collection", collection, "source", source)).statusCode()).isEqualTo(201);
	}

	private List<Map<String, Object>> search(String query) throws Exception {
		HttpResponse<String> response = get(query);
		assertThat(response.statusCode()).isEqualTo(200);
		return this.json.readValue(response.body(), new TypeReference<>() {
		});
	}

	private HttpResponse<String> get(String query) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(uri("/api/passages/search?" + query)).build();
		return this.http.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> post(Map<String, String> body) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(uri("/api/passages"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(this.json.writeValueAsString(body)))
			.build();
		return this.http.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String path) {
		return URI.create("http://127.0.0.1:" + this.port + path);
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

}
