package com.yahyaelomari.presales.evaluation;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import org.springframework.ai.document.Document;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** One question of the test set, and what a correct source looks like. */
record EvalCase(String id, String kind, String question, List<String> collections, List<Map<String, Object>> expect) {

	boolean isTrap() {
		return this.expect.isEmpty();
	}

	/** True when this chunk is one the question should have found. */
	boolean matches(Document document) {
		return this.expect.stream().anyMatch(rule -> matchesRule(rule, document));
	}

	private static boolean matchesRule(Map<String, Object> rule, Document document) {
		Map<String, Object> m = document.getMetadata();
		for (Map.Entry<String, Object> entry : rule.entrySet()) {
			String value = String.valueOf(entry.getValue());
			boolean ok = switch (entry.getKey()) {
				case "item_id", "source", "section" -> value.equals(m.get(entry.getKey()));
				case "source_prefix" -> String.valueOf(m.get("source")).startsWith(value);
				case "url" -> String.valueOf(m.get("url")).contains(value);
				case "contains" -> String.valueOf(document.getText()).contains(value);
				case "min_page" -> m.get("page") instanceof Number page && page.intValue() >= Integer.parseInt(value);
				case "max_page" -> m.get("page") instanceof Number page && page.intValue() <= Integer.parseInt(value);
				default -> throw new IllegalArgumentException("Unknown rule: " + entry.getKey());
			};
			if (!ok) {
				return false;
			}
		}
		return true;
	}

	@SuppressWarnings("unchecked")
	static List<EvalCase> load() throws IOException {
		try (InputStream in = new ClassPathResource("eval/questions.yaml").getInputStream()) {
			Map<String, Object> root = new Yaml().load(in);
			return ((List<Map<String, Object>>) root.get("questions")).stream()
				.map(q -> new EvalCase((String) q.get("id"), (String) q.get("kind"), (String) q.get("q"),
						(List<String>) q.getOrDefault("collections", List.of()),
						(List<Map<String, Object>>) q.getOrDefault("expect", List.of())))
				.toList();
		}
	}

}
