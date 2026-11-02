package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.ingest.WebSources.WebSource;

import tools.jackson.databind.json.JsonMapper;

/**
 * Saves public pages to disk as dated snapshots, so ingestion needs no network and can be
 * repeated. It honours robots.txt, waits between requests to a host, and can resume.
 */
@Component
public class WebFetcher {

	private static final Logger log = LoggerFactory.getLogger(WebFetcher.class);

	private static final String USER_AGENT = "presales-copilot-local/0.1 (personal study tool)";

	private static final Pattern LOC = Pattern.compile("<loc>\\s*([^<\\s]+)\\s*</loc>");

	private static final int MAX_BYTES = 5_000_000;

	private final HttpClient http = HttpClient.newBuilder()
		.followRedirects(HttpClient.Redirect.NORMAL)
		.connectTimeout(Duration.ofSeconds(15))
		.build();

	private final JsonMapper json;

	private Duration delay = Duration.ofSeconds(1);

	public WebFetcher(JsonMapper json) {
		this.json = json;
	}

	/** Package visible so tests do not wait a second per page. */
	void setDelay(Duration delay) {
		this.delay = delay;
	}

	public record Report(int fetched, int alreadyHad, int blockedByRobots, int failed) {
	}

	/** One line of a source's manifest: which URL was saved in which file, on which date. */
	record Page(String url, String file, String date) {
	}

	Report fetch(List<WebSource> sources, Path root) throws Exception {
		AtomicInteger fetched = new AtomicInteger();
		AtomicInteger had = new AtomicInteger();
		AtomicInteger blocked = new AtomicInteger();
		AtomicInteger failed = new AtomicInteger();

		// One thread per host, so each host sees one polite request at a time.
		Map<String, List<WebSource>> byHost = new LinkedHashMap<>();
		for (WebSource source : sources) {
			byHost.computeIfAbsent(host(source), h -> new ArrayList<>()).add(source);
		}
		Map<String, RobotsRules> robots = new ConcurrentHashMap<>();
		List<Thread> threads = new ArrayList<>();
		for (List<WebSource> group : byHost.values()) {
			threads.add(Thread.startVirtualThread(() -> {
				for (WebSource source : group) {
					try {
						fetchSource(source, root, robots, fetched, had, blocked, failed);
					}
					catch (IOException | RuntimeException ex) {
						log.warn("{}: {}", source.id(), ex.toString());
						failed.incrementAndGet();
					}
					catch (InterruptedException ex) {
						Thread.currentThread().interrupt();
						return;
					}
				}
			}));
		}
		for (Thread thread : threads) {
			thread.join();
		}
		return new Report(fetched.get(), had.get(), blocked.get(), failed.get());
	}

	private void fetchSource(WebSource source, Path root, Map<String, RobotsRules> robots, AtomicInteger fetched,
			AtomicInteger had, AtomicInteger blocked, AtomicInteger failed) throws IOException, InterruptedException {
		Path dir = root.resolve(source.id());
		Files.createDirectories(dir);
		Set<String> known = knownUrls(dir);
		for (String url : urls(source)) {
			if (known.contains(url)) {
				had.incrementAndGet();
				continue;
			}
			URI uri = URI.create(url);
			RobotsRules rules = robots.computeIfAbsent(uri.getScheme() + "://" + uri.getAuthority(), this::loadRobots);
			String path = (uri.getRawPath() == null || uri.getRawPath().isEmpty()) ? "/" : uri.getRawPath();
			if (!rules.allows(path)) {
				blocked.incrementAndGet();
				log.info("Blocked by robots.txt: {}", url);
				continue;
			}
			Thread.sleep(this.delay);
			try {
				HttpResponse<byte[]> response = get(uri);
				String type = response.headers().firstValue("content-type").orElse("");
				boolean sameHost = response.uri().getHost().equals(uri.getHost());
				if (response.statusCode() != 200 || !type.startsWith("text/") || !sameHost
						|| response.body().length > MAX_BYTES) {
					failed.incrementAndGet();
					log.warn("Skipped {}: status {}, type {}, final host {}", url, response.statusCode(), type,
							response.uri().getHost());
					continue;
				}
				String file = Integer.toHexString(url.hashCode()) + "-" + known.size() + ".html";
				Files.write(dir.resolve(file), response.body());
				Files.writeString(dir.resolve("manifest.jsonl"),
						this.json.writeValueAsString(new Page(url, file, LocalDate.now().toString())) + "\n",
						StandardOpenOption.CREATE, StandardOpenOption.APPEND);
				known.add(url);
				fetched.incrementAndGet();
			}
			catch (IOException ex) {
				failed.incrementAndGet();
				log.warn("Failed {}: {}", url, ex.toString());
			}
		}
		log.info("{}: done", source.id());
	}

	private Set<String> urls(WebSource source) throws IOException, InterruptedException {
		Set<String> urls = new LinkedHashSet<>(source.urls());
		if (source.sitemap() != null) {
			URI sitemap = URI.create(source.sitemap());
			String body = new String(get(sitemap).body(), StandardCharsets.UTF_8);
			Pattern exclude = (source.exclude() != null) ? Pattern.compile(source.exclude()) : null;
			Matcher locations = LOC.matcher(body);
			while (locations.find()) {
				String url = locations.group(1);
				try {
					URI uri = URI.create(url);
					if (sitemap.getHost().equals(uri.getHost()) && (exclude == null || !exclude.matcher(url).find())) {
						urls.add(url);
					}
				}
				catch (IllegalArgumentException ex) {
					// Real sitemaps contain broken links. One must not lose the whole source.
					log.warn("Malformed URL in sitemap, skipped: {}", url);
				}
			}
		}
		return urls;
	}

	private Set<String> knownUrls(Path dir) throws IOException {
		Set<String> known = new LinkedHashSet<>();
		for (Page page : readManifest(dir, this.json)) {
			known.add(page.url());
		}
		return known;
	}

	static List<Page> readManifest(Path dir, JsonMapper json) throws IOException {
		Path manifest = dir.resolve("manifest.jsonl");
		if (!Files.exists(manifest)) {
			return List.of();
		}
		return Files.readAllLines(manifest).stream().map(line -> json.readValue(line, Page.class)).toList();
	}

	private RobotsRules loadRobots(String origin) {
		try {
			HttpResponse<byte[]> response = get(URI.create(origin + "/robots.txt"));
			return (response.statusCode() == 200)
					? RobotsRules.parse(new String(response.body(), StandardCharsets.UTF_8)) : RobotsRules.allowAll();
		}
		catch (IOException ex) {
			log.warn("No robots.txt from {}: {}", origin, ex.toString());
			return RobotsRules.allowAll();
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

	private HttpResponse<byte[]> get(URI uri) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(uri).header("User-Agent", USER_AGENT).timeout(Duration.ofSeconds(30)).build();
		return this.http.send(request, HttpResponse.BodyHandlers.ofByteArray());
	}

	private static String host(WebSource source) {
		String first = (source.sitemap() != null) ? source.sitemap() : source.urls().getFirst();
		return URI.create(first).getHost();
	}

}
