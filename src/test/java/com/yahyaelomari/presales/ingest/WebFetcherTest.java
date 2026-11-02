package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;
import com.yahyaelomari.presales.ingest.WebSources.WebSource;

import tools.jackson.databind.json.JsonMapper;

/** Fetches from a small local server, so no real site is touched. */
class WebFetcherTest {

	private final List<String> requests = new CopyOnWriteArrayList<>();

	private final List<String> agents = new CopyOnWriteArrayList<>();

	private HttpServer server;

	private String base;

	private WebFetcher fetcher;

	private final JsonMapper json = JsonMapper.builder().build();

	@TempDir
	Path root;

	@BeforeEach
	void start() throws Exception {
		this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		this.base = "http://127.0.0.1:" + this.server.getAddress().getPort();
		this.server.createContext("/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			this.requests.add(path);
			this.agents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
			Map<String, String> pages = Map.of("/robots.txt", "User-agent: *\nDisallow: /secret/\n", "/sitemap.xml",
					"<urlset><url><loc>" + this.base + "/a</loc></url><url><loc>" + this.base + "/fr/a</loc></url>"
							+ "<url><loc>" + this.base + "/broken-[11]()-link</loc></url>"
							+ "<url><loc>https://elsewhere.example/x</loc></url></urlset>",
					"/a", "<html>page a</html>", "/fr/a", "<html>page fr</html>", "/secret/x", "<html>secret</html>");
			String body = pages.get(path);
			String type = path.equals("/binary") ? "application/pdf" : "text/html";
			byte[] bytes = (body != null) ? body.getBytes(StandardCharsets.UTF_8) : "gone".getBytes();
			exchange.getResponseHeaders().add("Content-Type", type);
			exchange.sendResponseHeaders((body != null || path.equals("/binary")) ? 200 : 404, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		this.server.start();
		this.fetcher = new WebFetcher(this.json);
		this.fetcher.setDelay(Duration.ofMillis(1));
	}

	@AfterEach
	void stop() {
		this.server.stop(0);
	}

	@Test
	void followsTheSitemapAndAppliesExclusionsAndStaysOnHost() throws Exception {
		WebSource source = new WebSource("s", "S", "product", this.base + "/sitemap.xml", "/fr/", List.of());

		WebFetcher.Report report = this.fetcher.fetch(List.of(source), this.root);

		assertThat(report.fetched()).isEqualTo(1);
		assertThat(this.requests).contains("/a").doesNotContain("/fr/a");
		List<WebFetcher.Page> pages = WebFetcher.readManifest(this.root.resolve("s"), this.json);
		assertThat(pages).hasSize(1);
		assertThat(pages.getFirst().url()).isEqualTo(this.base + "/a");
		assertThat(pages.getFirst().date()).isNotBlank();
		assertThat(Files.readString(this.root.resolve("s").resolve(pages.getFirst().file()))).contains("page a");
	}

	@Test
	void neverRequestsWhatRobotsForbids() throws Exception {
		WebSource source = new WebSource("s", "S", "product", null, null, List.of(this.base + "/secret/x"));

		WebFetcher.Report report = this.fetcher.fetch(List.of(source), this.root);

		assertThat(report.blockedByRobots()).isEqualTo(1);
		assertThat(this.requests).doesNotContain("/secret/x");
	}

	@Test
	void resumesWithoutFetchingAgain() throws Exception {
		WebSource source = new WebSource("s", "S", "product", null, null, List.of(this.base + "/a"));

		this.fetcher.fetch(List.of(source), this.root);
		this.requests.clear();
		WebFetcher.Report second = this.fetcher.fetch(List.of(source), this.root);

		assertThat(second.alreadyHad()).isEqualTo(1);
		assertThat(second.fetched()).isZero();
		assertThat(this.requests).doesNotContain("/a");
	}

	@Test
	void reportsFailuresAndKeepsGoing() throws Exception {
		WebSource source = new WebSource("s", "S", "product", null, null,
				List.of(this.base + "/missing", this.base + "/binary", this.base + "/a"));

		WebFetcher.Report report = this.fetcher.fetch(List.of(source), this.root);

		assertThat(report.failed()).isEqualTo(2);
		assertThat(report.fetched()).isEqualTo(1);
	}

	@Test
	void identifiesItselfHonestly() throws Exception {
		this.fetcher.fetch(List.of(new WebSource("s", "S", "product", null, null, List.of(this.base + "/a"))), this.root);

		assertThat(this.agents).allMatch(a -> a.contains("presales-copilot-local"));
	}

	@Test
	void theConfiguredSourcesLoadAndAreComplete() throws Exception {
		List<WebSource> sources = WebSources.load();

		assertThat(sources).extracting(WebSource::id)
			.contains("ostorlab-docs", "nowsecure", "appknox", "oversecured", "immuniweb", "datatheorem", "mobsf",
					"checkmarx", "veracode", "snyk");
		assertThat(sources).allSatisfy(s -> assertThat(s.collection()).isIn("product", "competitors", "compliance", "customers"));
	}

}
