package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import com.yahyaelomari.presales.knowledge.KnowledgeCollection;

/**
 * Loads the OWASP standards from local clones. Each control or test is its own unit, with its
 * ID in the header of every chunk. OWASP content is CC BY-SA 4.0: the licence stays with each chunk.
 */
@Component
public class OwaspIngester {

	private static final Logger log = LoggerFactory.getLogger(OwaspIngester.class);

	private static final String LICENCE = "CC BY-SA 4.0, OWASP";

	/** Prose sections can spread over several chunks, so neighbours share a little text. */
	private static final int OVERLAP_TOKENS = 30;

	private record Set(String repo, String folder, String sourceName, boolean recursive, boolean wholeFile) {
	}

	private static final List<Set> SETS = List.of(new Set("masvs", "controls", "OWASP MASVS", false, true),
			new Set("mastg", "tests-beta", "OWASP MASTG", true, false), new Set("mastg", "tests", "OWASP MASTG", true, false),
			new Set("mastg", "knowledge", "OWASP MASTG", true, false),
			new Set("mastg", "best-practices", "OWASP MASTG", true, false),
			new Set("mastg", "techniques", "OWASP MASTG", true, false),
			new Set("www-project-mobile-top-10", "2023-risks", "OWASP Mobile Top 10 2023", false, false),
			new Set("API-Security", "editions/2023/en", "OWASP API Security Top 10 2023", false, false));

	public record Report(int files, int skipped, int unchanged, int chunks) {
	}

	private final Chunker chunker;

	private final ChunkStore store;

	public OwaspIngester(Chunker chunker, ChunkStore store) {
		this.chunker = chunker;
		this.store = store;
	}

	public Report ingest(Path root) throws IOException {
		String date = Files.exists(root.resolve("FETCHED_ON")) ? Files.readString(root.resolve("FETCHED_ON")).strip() : "unknown";
		int files = 0, skipped = 0, unchanged = 0, chunks = 0;
		for (Set set : SETS) {
			Path folder = root.resolve(set.repo()).resolve(set.folder());
			if (!Files.isDirectory(folder)) {
				log.warn("Missing {}, skipped", folder);
				continue;
			}
			for (Path file : markdownFiles(folder, set.recursive())) {
				List<ChunkStore.Chunk> fileChunks = chunksOf(set, root.resolve(set.repo()), file, date);
				if (fileChunks.isEmpty()) {
					skipped++;
					continue;
				}
				files++;
				chunks += fileChunks.size();
				String key = "owasp/" + set.repo() + "/" + root.resolve(set.repo()).relativize(file);
				if (this.store.replace(key, fileChunks) == ChunkStore.Outcome.UNCHANGED) {
					unchanged++;
				}
			}
		}
		return new Report(files, skipped, unchanged, chunks);
	}

	private static List<Path> markdownFiles(Path folder, boolean recursive) throws IOException {
		try (Stream<Path> paths = recursive ? Files.walk(folder) : Files.list(folder)) {
			return paths.filter(p -> {
				String name = p.getFileName().toString();
				return name.endsWith(".md") && !name.equals("index.md") && !isFrontMatterOfBook(p, name);
			}).sorted().toList();
		}
	}

	// The API Top 10 risks are the 0xa* files. The others are its cover, licence and notes.
	private static boolean isFrontMatterOfBook(Path path, String name) {
		return path.toString().contains("editions/2023/en") && !name.startsWith("0xa");
	}

	private List<ChunkStore.Chunk> chunksOf(Set set, Path repoRoot, Path file, String date) throws IOException {
		String raw = Files.readString(file, StandardCharsets.UTF_8);
		Map<String, Object> front = frontMatter(raw);
		Object status = front.get("status");
		if ("deprecated".equals(status) || "placeholder".equals(status)) {
			return List.of();
		}

		String fileName = file.getFileName().toString().replaceFirst("\\.md$", "");
		String itemId = (front.get("id") != null) ? String.valueOf(front.get("id")) : fileName;
		String body = raw.replaceFirst("(?s)\\A---\\R.*?\\R---\\R", "");

		MarkdownDocumentReaderConfig config = MarkdownDocumentReaderConfig.builder()
			.withHorizontalRuleCreateDocument(false)
			.withIncludeCodeBlock(false)
			.withIncludeBlockquote(false)
			.build();
		List<Document> sections = new MarkdownDocumentReader(new ByteArrayResource(body.getBytes(StandardCharsets.UTF_8)),
				config).get();

		String title = (front.get("title") != null) ? String.valueOf(front.get("title")) : firstHeading(sections, itemId);
		String heading = itemId.equals(title) ? itemId : itemId + ": " + title;
		String url = "https://github.com/OWASP/" + set.repo() + "/blob/master/" + repoRoot.relativize(file);

		if (set.wholeFile()) {
			// A control is one unit: its statement and description belong in one chunk.
			String joined = sections.stream()
				.map(Document::getText)
				.filter(t -> t != null && !t.isBlank())
				.collect(java.util.stream.Collectors.joining("\n\n"));
			return this.chunker.chunk(heading, joined, 0)
				.stream()
				.map(chunk -> new ChunkStore.Chunk(chunk, metadata(set, heading, itemId, url, date, null)))
				.toList();
		}

		List<ChunkStore.Chunk> chunks = new ArrayList<>();
		for (Document section : sections) {
			String text = section.getText();
			if (text == null || text.isBlank() || "code_block".equals(section.getMetadata().get("category"))) {
				continue;
			}
			String sectionTitle = (String) section.getMetadata().get("title");
			String header = (sectionTitle == null || sectionTitle.equals(itemId)) ? heading : heading + " | " + sectionTitle;
			for (String chunk : this.chunker.chunk(header, text, OVERLAP_TOKENS)) {
				chunks.add(new ChunkStore.Chunk(chunk, metadata(set, heading, itemId, url, date, sectionTitle)));
			}
		}
		return chunks;
	}

	private static Map<String, Object> metadata(Set set, String title, String itemId, String url, String date,
			String section) {
		Map<String, Object> metadata = new HashMap<>();
		metadata.put("collection", KnowledgeCollection.DOMAIN.key());
		metadata.put("source", set.sourceName());
		metadata.put("title", title);
		metadata.put("item_id", itemId);
		metadata.put("url", url);
		metadata.put("date", date);
		metadata.put("licence", LICENCE);
		if (section != null) {
			metadata.put("section", section);
		}
		return metadata;
	}

	private static String firstHeading(List<Document> sections, String fallback) {
		return sections.stream()
			.map(s -> (String) s.getMetadata().get("title"))
			.filter(t -> t != null && !t.isBlank())
			.findFirst()
			.orElse(fallback);
	}

	private static Map<String, Object> frontMatter(String raw) {
		if (!raw.startsWith("---")) {
			return Map.of();
		}
		int end = raw.indexOf("\n---", 3);
		if (end < 0) {
			return Map.of();
		}
		try {
			Object parsed = new Yaml().load(raw.substring(3, end));
			if (parsed instanceof Map<?, ?> map) {
				Map<String, Object> result = new HashMap<>();
				map.forEach((k, v) -> result.put(String.valueOf(k), v));
				return result;
			}
		}
		catch (YAMLException ex) {
			log.warn("Unreadable front matter, ignored: {}", ex.getMessage());
		}
		return Map.of();
	}

}
