package com.yahyaelomari.presales.answering;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.yahyaelomari.presales.knowledge.KnowledgeCollection;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Three ranked lists, merged by rank: meaning, exact words, and exact IDs ordered by meaning
 * among the chunks that hold them. A reranker then orders the best candidates. Spring AI's
 * vector store has no full-text search, so this part is plain SQL on the same table.
 */
@Component
public class HybridRetriever implements DocumentRetriever {

	private static final Logger log = LoggerFactory.getLogger(HybridRetriever.class);

	/** Query context key: the collection keys to search. */
	public static final String COLLECTIONS = "collections";

	/** Query context key: {@link Mode#VECTOR_ONLY} lets the evaluation compare the two. */
	public static final String MODE = "mode";

	/** Document metadata key: which lists found this chunk. */
	public static final String FOUND_BY = "found_by";

	/** Document metadata key: the last page, when neighbours from the next page were added. */
	public static final String PAGE_END = "page_end";

	public enum Mode {

		HYBRID, VECTOR_ONLY

	}

	private static final int CANDIDATES = 30;

	/** Enough for a unit spread over a few chunks, while leaving room for other sources. */
	private static final int MAX_PINNED = 4;

	private static final Set<String> DEFAULT_COLLECTIONS = Arrays.stream(KnowledgeCollection.values())
		.filter(c -> c != KnowledgeCollection.ME)
		.map(KnowledgeCollection::key)
		.collect(Collectors.toSet());

	private final EmbeddingModel embeddingModel;

	private final JdbcTemplate jdbc;

	private final TransactionTemplate transaction;

	private final JsonMapper json;

	private final RetrievalProperties properties;

	private final CrossEncoderReranker reranker;

	public HybridRetriever(EmbeddingModel embeddingModel, JdbcTemplate jdbc, TransactionTemplate transaction, JsonMapper json,
			RetrievalProperties properties, CrossEncoderReranker reranker) {
		this.reranker = reranker;
		this.embeddingModel = embeddingModel;
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.json = json;
		this.properties = properties;
	}

	@Override
	@SuppressWarnings("unchecked")
	public List<Document> retrieve(Query query) {
		Object requested = query.context().get(COLLECTIONS);
		List<String> collections = new ArrayList<>((requested instanceof Iterable<?>) ? toStrings((Iterable<Object>) requested) : DEFAULT_COLLECTIONS);
		Mode mode = (query.context().get(MODE) instanceof Mode m) ? m : Mode.HYBRID;
		String vector = Arrays.toString(this.embeddingModel.embed(query.text()));
		String in = String.join(",", Collections.nCopies(collections.size(), "?"));

		return this.transaction.execute(status -> {
			// With a filter, the index alone can return too few rows: it finds 40 near neighbours,
			// then the filter throws most away. Iterative scan keeps going until there are enough.
			this.jdbc.execute("SET LOCAL hnsw.iterative_scan = strict_order");
			this.jdbc.execute("SET LOCAL hnsw.ef_search = 100");

			List<String> byMeaning = vectorSearch(vector, collections, in);
			Set<String> exact = new HashSet<>();
			List<List<String>> rankings = new ArrayList<>(List.of(byMeaning));
			List<String> byWords = List.of();
			List<String> byId = List.of();
			List<String> pinned = List.of();
			if (mode == Mode.HYBRID) {
				pinned = theUnitsThemselves(QueryTerms.ids(query.text()), vector, collections, in);
				byWords = keywordSearch(QueryTerms.keywordQuery(query.text()), collections, in);
				byId = idSearch(QueryTerms.ids(query.text()), vector, collections, in);
				exact.addAll(byId);
				rankings.add(byWords);
				rankings.add(byId);
			}
			// A chunk that is the asked-for control or requirement comes before those that only mention it.
			Set<String> ordered = new LinkedHashSet<>(pinned);
			ordered.addAll(ReciprocalRankFusion.fuse(rankings));
			exact.addAll(pinned);

			Map<String, List<String>> foundBy = new HashMap<>();
			note(foundBy, byMeaning, "meaning");
			note(foundBy, byWords, "words");
			note(foundBy, byId, "id");
			note(foundBy, pinned, "unit");
			List<String> candidates = new ArrayList<>(ordered);
			if (mode == Mode.HYBRID && this.properties.rerankCandidates() > 0) {
				candidates = reranked(query.text(), candidates, pinned);
			}
			return load(candidates, vector, exact, foundBy);
		});
	}

	private List<String> vectorSearch(String vector, List<String> collections, String in) {
		List<Object> args = new ArrayList<>(collections);
		args.add(vector);
		args.add(CANDIDATES);
		return this.jdbc.queryForList("SELECT id::text FROM vector_store WHERE metadata->>'collection' IN (" + in
				+ ") ORDER BY embedding <=> ?::vector LIMIT ?", String.class, args.toArray());
	}

	private List<String> keywordSearch(String tsQuery, List<String> collections, String in) {
		if (tsQuery.isEmpty()) {
			return List.of();
		}
		return this.jdbc.queryForList("SELECT id::text FROM vector_store WHERE content_tsv @@ to_tsquery('simple', ?) "
				+ "AND metadata->>'collection' IN (" + in + ") ORDER BY ts_rank_cd(content_tsv, to_tsquery('simple', ?)) DESC, id LIMIT ?",
				String.class, reordered(tsQuery, collections));
	}

	private static Object[] reordered(String tsQuery, List<String> collections) {
		List<Object> args = new ArrayList<>();
		args.add(tsQuery);
		args.addAll(collections);
		args.add(tsQuery);
		args.add(CANDIDATES);
		return args.toArray();
	}

	private List<String> theUnitsThemselves(List<String> ids, String vector, List<String> collections, String in) {
		if (ids.isEmpty()) {
			return List.of();
		}
		List<String> lowered = ids.stream().map(id -> id.toLowerCase(Locale.ROOT)).toList();
		String values = String.join(",", Collections.nCopies(lowered.size(), "?"));
		List<Object> args = new ArrayList<>(lowered);
		args.addAll(lowered);
		args.addAll(lowered);
		args.addAll(collections);
		args.add(vector);
		args.add(MAX_PINNED);
		return this.jdbc.queryForList("SELECT id::text FROM vector_store WHERE (lower(metadata->>'item_id') IN (" + values
				+ ") OR lower(metadata->>'section') IN (" + values + ") OR lower(metadata->>'section') IN ("
				+ String.join(",", Collections.nCopies(lowered.size(), "'requirement ' || ?")) + ")) AND metadata->>'collection' IN (" + in
				+ ") ORDER BY embedding <=> ?::vector LIMIT ?", String.class, args.toArray());
	}

	private List<String> idSearch(List<String> ids, String vector, List<String> collections, String in) {
		if (ids.isEmpty()) {
			return List.of();
		}
		String phrases = String.join(" || ", Collections.nCopies(ids.size(), "phraseto_tsquery('simple', ?)"));
		List<Object> args = new ArrayList<>(ids);
		args.addAll(collections);
		args.add(vector);
		args.add(CANDIDATES);
		return this.jdbc.queryForList("SELECT id::text FROM vector_store WHERE content_tsv @@ (" + phrases
				+ ") AND metadata->>'collection' IN (" + in + ") ORDER BY embedding <=> ?::vector LIMIT ?", String.class,
				args.toArray());
	}

	private List<Document> load(List<String> ordered, String vector, Set<String> exact, Map<String, List<String>> foundBy) {
		if (ordered.isEmpty()) {
			return List.of();
		}
		String in = String.join(",", Collections.nCopies(ordered.size(), "?"));
		List<Object> args = new ArrayList<>();
		args.add(vector);
		args.addAll(ordered);
		Map<String, Document> rows = new HashMap<>();
		this.jdbc.query("SELECT id::text id, content, metadata::text metadata, 1 - (embedding <=> ?::vector) score "
				+ "FROM vector_store WHERE id::text IN (" + in + ")", rs -> {
					rows.put(rs.getString("id"), toDocument(rs, foundBy));
				}, args.toArray());

		List<Document> kept = new ArrayList<>();
		for (String id : ordered) {
			Document document = rows.get(id);
			// A shared word alone proves nothing: it must also be close in meaning, or hold the exact ID.
			if (document != null && (document.getScore() >= this.properties.minSimilarity() || exact.contains(id))) {
				kept.add(document);
				if (kept.size() == this.properties.topK()) {
					break;
				}
			}
		}
		return withNeighbours(kept);
	}

	/**
	 * Small to big: small chunks are found precisely, then each one gets the chunks around it
	 * in the same section, so the model reads the whole thought and not a cut-off piece.
	 */
	private List<Document> withNeighbours(List<Document> found) {
		Set<String> used = new HashSet<>();
		found.forEach(d -> used.add(d.getId()));
		Set<String> absorbed = new HashSet<>();
		List<Document> expanded = new ArrayList<>();
		for (Document document : found) {
			if (absorbed.contains(document.getId())) {
				continue;
			}
			Object key = document.getMetadata().get("source_key");
			if (!(key instanceof String sourceKey) || !(document.getMetadata().get("chunk_index") instanceof Number index)) {
				expanded.add(document);
				continue;
			}
			String before = "";
			String after = "";
			Number firstPage = (Number) document.getMetadata().get("page");
			Number lastPage = firstPage;
			for (Map<String, Object> row : this.jdbc.queryForList(
					"SELECT id::text id, content, metadata->>'section' section, (metadata->>'chunk_index')::int idx, "
							+ "(metadata->>'page')::int page FROM vector_store WHERE metadata->>'source_key' = ? "
							+ "AND (metadata->>'chunk_index')::int IN (?, ?)",
					sourceKey, index.intValue() - 1, index.intValue() + 1)) {
				if (!java.util.Objects.equals(row.get("section"), document.getMetadata().get("section"))) {
					continue;
				}
				String id = (String) row.get("id");
				if (used.contains(id)) {
					absorbed.add(id);
				}
				String body = bodyOf((String) row.get("content"));
				boolean isBefore = ((Number) row.get("idx")).intValue() < index.intValue();
				Number page = (Number) row.get("page");
				if (isBefore) {
					before = body + "\n\n";
					firstPage = (page != null) ? page : firstPage;
				}
				else {
					after = "\n\n" + body;
					lastPage = (page != null) ? page : lastPage;
				}
			}
			String text = document.getText();
			int headerEnd = text.indexOf('\n');
			String header = (headerEnd >= 0) ? text.substring(0, headerEnd + 1) : "";
			Map<String, Object> metadata = new HashMap<>(document.getMetadata());
			if (firstPage != null) {
				metadata.put("page", firstPage.intValue());
				metadata.put(PAGE_END, lastPage.intValue());
			}
			expanded.add(Document.builder()
				.id(document.getId())
				.text(header + before + bodyOf(text) + after)
				.metadata(metadata)
				.score(document.getScore())
				.build());
		}
		return expanded;
	}

	private static String bodyOf(String chunk) {
		int headerEnd = chunk.indexOf('\n');
		return (headerEnd >= 0) ? chunk.substring(headerEnd + 1) : chunk;
	}

	private Document toDocument(ResultSet rs, Map<String, List<String>> foundBy) throws SQLException {
		Map<String, Object> metadata = new HashMap<>(this.json.readValue(rs.getString("metadata"), new TypeReference<Map<String, Object>>() {
		}));
		String id = rs.getString("id");
		metadata.put(FOUND_BY, foundBy.getOrDefault(id, List.of()));
		return Document.builder().id(id).text(rs.getString("content")).metadata(metadata).score(rs.getDouble("score")).build();
	}

	/** Pinned units keep their place: the reranker orders what search merely suggests. */
	private List<String> reranked(String question, List<String> ordered, List<String> pinned) {
		List<String> rest = ordered.stream().filter(id -> !pinned.contains(id)).limit(this.properties.rerankCandidates()).toList();
		if (rest.isEmpty()) {
			return ordered;
		}
		String in = String.join(",", Collections.nCopies(rest.size(), "?"));
		Map<String, String> texts = new HashMap<>();
		this.jdbc.query("SELECT id::text id, content FROM vector_store WHERE id::text IN (" + in + ")",
				rs -> { texts.put(rs.getString("id"), rs.getString("content")); }, rest.toArray());
		List<String> ids = rest.stream().filter(texts::containsKey).toList();
		try {
			List<Double> scores = this.reranker.scores(question, ids.stream().map(texts::get).toList());
			List<String> result = new ArrayList<>(pinned);
			result.addAll(CrossEncoderReranker.ordered(ids, scores));
			return result;
		}
		catch (RuntimeException ex) {
			// Worse order beats no answer, for instance when the model cannot be downloaded.
			log.warn("Reranker unavailable, keeping the search order: {}", ex.toString());
			return ordered;
		}
	}

	private static void note(Map<String, List<String>> foundBy, List<String> ids, String list) {
		ids.forEach(id -> foundBy.computeIfAbsent(id, k -> new ArrayList<>()).add(list));
	}

	private static List<String> toStrings(Iterable<Object> values) {
		List<String> strings = new ArrayList<>();
		values.forEach(v -> strings.add(String.valueOf(v)));
		return strings;
	}

}
