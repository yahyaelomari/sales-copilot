package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** The approved list of public sites, from web-sources.yaml. Nothing outside it is ever fetched. */
final class WebSources {

	record WebSource(String id, String name, String collection, String sitemap, String exclude, List<String> urls) {
	}

	private WebSources() {
	}

	@SuppressWarnings("unchecked")
	static List<WebSource> load() throws IOException {
		try (InputStream in = new ClassPathResource("web-sources.yaml").getInputStream()) {
			Map<String, Object> root = new Yaml().load(in);
			return ((List<Map<String, Object>>) root.get("sources")).stream()
				.map(s -> new WebSource((String) s.get("id"), (String) s.get("name"), (String) s.get("collection"),
						(String) s.get("sitemap"), (String) s.get("exclude"), (List<String>) s.getOrDefault("urls", List.of())))
				.toList();
		}
	}

}
