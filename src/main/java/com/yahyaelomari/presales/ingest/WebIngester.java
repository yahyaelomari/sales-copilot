package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.ingest.WebSources.WebSource;

import tools.jackson.databind.json.JsonMapper;

/** Turns the saved pages into chunks, one section per heading. Scripts, menus and footers are dropped. */
@Component
public class WebIngester {

	private static final int OVERLAP_TOKENS = 30;

	private static final int MIN_PAGE_CHARS = 150;

	private static final int MAX_HEADER_CHARS = 110;

	private static final String BLOCKS = "h1,h2,h3,h4,p,li,tr,dt,dd,blockquote";

	public record Report(int pages, int thin, int unchanged, int chunks) {
	}

	/** One heading's worth of text from a page. */
	record Section(String title, String text) {
	}

	/** Package visible for tests. */
	record ParsedPage(String title, List<Section> sections) {
	}

	private final Chunker chunker;

	private final ChunkStore store;

	private final JsonMapper json;

	public WebIngester(Chunker chunker, ChunkStore store, JsonMapper json) {
		this.chunker = chunker;
		this.store = store;
		this.json = json;
	}

	Report ingest(List<WebSource> sources, Path root) throws IOException {
		int pages = 0, thin = 0, unchanged = 0, chunks = 0;
		for (WebSource source : sources) {
			Path dir = root.resolve(source.id());
			for (WebFetcher.Page page : WebFetcher.readManifest(dir, this.json)) {
				String content = Files.readString(dir.resolve(page.file()), StandardCharsets.UTF_8);
				ParsedPage parsed = parse(content, page.url());
				List<ChunkStore.Chunk> pageChunks = toChunks(source, page, parsed);
				if (pageChunks.isEmpty()) {
					thin++;
					continue;
				}
				pages++;
				chunks += pageChunks.size();
				if (this.store.replace("web/" + source.id() + "/" + page.url(), pageChunks) == ChunkStore.Outcome.UNCHANGED) {
					unchanged++;
				}
			}
		}
		return new Report(pages, thin, unchanged, chunks);
	}

	private List<ChunkStore.Chunk> toChunks(WebSource source, WebFetcher.Page page, ParsedPage parsed) {
		int total = parsed.sections().stream().mapToInt(s -> s.text().length()).sum();
		if (total < MIN_PAGE_CHARS) {
			return List.of();
		}
		List<ChunkStore.Chunk> chunks = new ArrayList<>();
		for (Section section : parsed.sections()) {
			boolean untitled = section.title() == null || section.title().equals(parsed.title());
			String header = untitled ? parsed.title() : parsed.title() + " | " + section.title();
			if (header.length() > MAX_HEADER_CHARS) {
				header = header.substring(0, MAX_HEADER_CHARS);
			}
			for (String chunk : this.chunker.chunk(header, section.text(), OVERLAP_TOKENS)) {
				Map<String, Object> metadata = new HashMap<>();
				metadata.put("collection", source.collection());
				metadata.put("source", source.name());
				metadata.put("title", parsed.title());
				metadata.put("url", page.url());
				metadata.put("date", page.date());
				if (!untitled) {
					metadata.put("section", section.title());
				}
				chunks.add(new ChunkStore.Chunk(chunk, metadata));
			}
		}
		return chunks;
	}

	/** Package visible for tests. */
	static ParsedPage parse(String content, String url) {
		String html = content;
		if (url.endsWith(".md")) {
			html = HtmlRenderer.builder().build().render(Parser.builder().build().parse(content));
		}
		Document document = Jsoup.parse(html, url);
		document.select("script,style,noscript,svg,template,nav,header,footer,aside,form,pre").remove();
		Element main = document.selectFirst("main");
		if (main == null) {
			main = document.selectFirst("article");
		}
		if (main == null) {
			main = document.body();
		}

		Element h1 = main.selectFirst("h1");
		String title = (h1 != null) ? h1.text() : document.title().strip();
		if (title.isEmpty()) {
			title = url;
		}

		List<Section> sections = new ArrayList<>();
		String current = null;
		StringBuilder text = new StringBuilder();
		int captured = 0;
		for (Element element : main.select(BLOCKS)) {
			// Take the innermost blocks only, or a list item and its paragraph would both count.
			if (element.select(BLOCKS).size() > 1) {
				continue;
			}
			String own = element.text().strip();
			if (own.isEmpty()) {
				continue;
			}
			if (element.tagName().matches("h[1-4]")) {
				flush(sections, current, text);
				current = own;
				continue;
			}
			text.append(own).append("\n\n");
			captured += own.length();
		}
		flush(sections, current, text);

		// Pages built from plain divs have few semantic blocks: read the whole text instead.
		String whole = main.text();
		if (captured < whole.length() * 0.4) {
			return new ParsedPage(title, List.of(new Section(null, whole)));
		}
		return new ParsedPage(title, sections);
	}

	private static void flush(List<Section> sections, String title, StringBuilder text) {
		if (!text.toString().isBlank()) {
			sections.add(new Section(title, text.toString().strip()));
		}
		text.setLength(0);
	}

}
