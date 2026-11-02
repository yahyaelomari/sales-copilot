package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.yahyaelomari.presales.ingest.WebSources.WebSource;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@ActiveProfiles("test")
class WebIngesterTest {

	private static final String PAGE = """
			<html><head><title>Account Takeover | Docs</title><script>var bad = 'SCRIPT_MARKER';</script></head>
			<body><nav>NAV_MARKER</nav><header>HEADER_MARKER</header>
			<main><article>
			<h1>Account Takeover</h1>
			<p>Risk: critical.</p>
			<h2>Description</h2>
			<p>Attackers gain control of user accounts through weak authentication and session flaws in the app.</p>
			<ul><li><p>Cross-site scripting steals tokens from the session of the victim.</p></li></ul>
			<h2>Recommendation</h2>
			<p>Use multi-factor authentication for every sensitive action taken inside the mobile application.</p>
			<pre>CODE_MARKER()</pre>
			</article></main><footer>FOOTER_MARKER</footer></body></html>
			""";

	@TempDir
	Path root;

	@Autowired
	WebIngester ingester;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	JsonMapper json;

	private final WebSource source = new WebSource("s", "Ostorlab documentation", "product", null, null, List.of());

	@BeforeEach
	void empty() {
		this.jdbc.execute("TRUNCATE vector_store");
	}

	@Test
	void parsesSectionsAndDropsTheChrome() {
		WebIngester.ParsedPage page = WebIngester.parse(PAGE, "https://x/kb");

		assertThat(page.title()).isEqualTo("Account Takeover");
		assertThat(page.sections()).extracting(WebIngester.Section::title)
			.containsExactly("Account Takeover", "Description", "Recommendation");
		String all = page.sections().toString();
		assertThat(all).contains("Risk: critical", "Cross-site scripting");
		assertThat(all).doesNotContain("SCRIPT_MARKER", "NAV_MARKER", "HEADER_MARKER", "FOOTER_MARKER", "CODE_MARKER");
	}

	@Test
	void aNestedParagraphIsNotCountedTwice() {
		String all = WebIngester.parse(PAGE, "https://x/kb").sections().toString();

		assertThat(all.indexOf("Cross-site")).isEqualTo(all.lastIndexOf("Cross-site"));
	}

	@Test
	void aPageOfPlainDivsIsStillRead() {
		String divs = "<html><title>Pricing</title><body><main><div>Plan one costs little.</div><div>Plan two costs more.</div></main></body></html>";

		assertThat(WebIngester.parse(divs, "https://x/p").sections().toString()).contains("Plan one", "Plan two");
	}

	@Test
	void readsMarkdownFiles() {
		WebIngester.ParsedPage page = WebIngester.parse("# OXO\n\n## Install\n\nRun pip install.\n\n```\nCODE_MARKER\n```\n", "https://x/README.md");

		assertThat(page.title()).isEqualTo("OXO");
		assertThat(page.sections().toString()).contains("Run pip install").doesNotContain("CODE_MARKER");
	}

	@Test
	void storesChunksWithTheirUrlDateAndCollectionAndCanRepeat() throws Exception {
		savePage("a.html", "https://docs.example/kb/takeover", PAGE);

		WebIngester.Report first = this.ingester.ingest(List.of(this.source), this.root);
		Map<String, Object> row = this.jdbc.queryForMap(
				"SELECT content, metadata->>'collection' c, metadata->>'source' s, metadata->>'url' u, metadata->>'date' d, metadata->>'section' x "
						+ "FROM vector_store WHERE metadata->>'section' = 'Recommendation'");
		WebIngester.Report second = this.ingester.ingest(List.of(this.source), this.root);

		assertThat(first.pages()).isEqualTo(1);
		assertThat(row.get("c")).isEqualTo("product");
		assertThat(row.get("s")).isEqualTo("Ostorlab documentation");
		assertThat(row.get("u")).isEqualTo("https://docs.example/kb/takeover");
		assertThat(row.get("d")).isEqualTo("2026-11-02");
		assertThat((String) row.get("content")).startsWith("Account Takeover | Recommendation\n");
		assertThat(second.unchanged()).isEqualTo(1);
	}

	@Test
	void skipsAThinPage() throws Exception {
		savePage("a.html", "https://x/empty", "<html><title>T</title><body><main><p>Loading</p></main></body></html>");

		assertThat(this.ingester.ingest(List.of(this.source), this.root).thin()).isEqualTo(1);
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class)).isZero();
	}

	private void savePage(String file, String url, String html) throws Exception {
		Path dir = this.root.resolve("s");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve(file), html);
		Files.writeString(dir.resolve("manifest.jsonl"),
				this.json.writeValueAsString(new WebFetcher.Page(url, file, "2026-11-02")) + "\n");
	}

}
