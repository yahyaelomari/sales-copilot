package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** The catalogue of PDFs: real titles and authors live here, never taken from file names. */
final class PdfSources {

	enum Splitter {

		ARTICLE, PCI, PAGES

	}

	record PdfSource(String id, Path file, String collection, String source, String title, String url, Splitter splitter,
			String lang, String licence) {
	}

	private PdfSources() {
	}

	/** The public catalogue, plus the private one if it exists. */
	static List<PdfSource> load(Path privateCatalogue) throws IOException {
		List<PdfSource> sources = new ArrayList<>();
		try (InputStream in = new ClassPathResource("pdf-sources.yaml").getInputStream()) {
			sources.addAll(parse(in));
		}
		if (Files.exists(privateCatalogue)) {
			try (InputStream in = Files.newInputStream(privateCatalogue)) {
				sources.addAll(parse(in));
			}
		}
		return sources;
	}

	@SuppressWarnings("unchecked")
	private static List<PdfSource> parse(InputStream in) {
		Map<String, Object> root = new Yaml().load(in);
		return ((List<Map<String, Object>>) root.get("sources")).stream()
			.map(s -> new PdfSource((String) s.get("id"), Path.of((String) s.get("file")), (String) s.get("collection"),
					(String) s.get("source"), (String) s.get("title"), (String) s.get("url"),
					Splitter.valueOf((String) s.get("splitter")), (String) s.get("lang"), (String) s.get("licence")))
			.toList();
	}

}
