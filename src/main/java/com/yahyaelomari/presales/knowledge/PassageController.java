package com.yahyaelomari.presales.knowledge;

import java.util.List;
import java.util.Map;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Adds passages and finds them by meaning. */
@RestController
@RequestMapping("/api/passages")
public class PassageController {

	private static final int MAX_RESULTS = 20;

	private final VectorStore vectorStore;

	public PassageController(VectorStore vectorStore) {
		this.vectorStore = vectorStore;
	}

	public record NewPassage(String text, String collection, String source) {
	}

	public record Created(String id) {
	}

	public record Match(String id, String text, String collection, String source, double score) {
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public Created add(@RequestBody NewPassage passage) {
		if (passage.text() == null || passage.text().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "text is required");
		}
		if (passage.source() == null || passage.source().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "source is required");
		}
		KnowledgeCollection collection = parseCollection(passage.collection());
		Document document = new Document(passage.text(),
				Map.of("collection", collection.key(), "source", passage.source()));
		this.vectorStore.add(List.of(document));
		return new Created(document.getId());
	}

	@GetMapping("/search")
	public List<Match> search(@RequestParam String q, @RequestParam(required = false) String collection,
			@RequestParam(defaultValue = "5") int topK) {
		if (q.isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "q is required");
		}
		SearchRequest.Builder request = SearchRequest.builder()
			.query(q)
			.topK(Math.clamp(topK, 1, MAX_RESULTS))
			.similarityThresholdAll();
		if (collection != null) {
			request.filterExpression(
					new FilterExpressionBuilder().eq("collection", parseCollection(collection).key()).build());
		}
		return this.vectorStore.similaritySearch(request.build()).stream().map(PassageController::toMatch).toList();
	}

	private static KnowledgeCollection parseCollection(String key) {
		return KnowledgeCollection.fromKey(String.valueOf(key))
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown collection"));
	}

	private static Match toMatch(Document d) {
		return new Match(d.getId(), d.getText(), (String) d.getMetadata().get("collection"),
				(String) d.getMetadata().get("source"), d.getScore());
	}

}
