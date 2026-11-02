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
 * among the chunks that hold them. Spring AI's vector store has no full-text search, so this
 * part is plain SQL on the same table.
 */
@Component
public class HybridRetriever implements DocumentRetriever {

	/** Query context key: the collection keys to search. */
	public static final String COLLECTIONS = "collections";

	/** Query context key: {@link Mode#VECTOR_ONLY} lets the evaluation compare the two. */
	public static final String MODE = "mode";

	/** Document metadata key: which lists found this chunk. */
	public static final String FOUND_BY = "found_by";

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

	public HybridRetriever(EmbeddingModel embeddingModel, JdbcTemplate jdbc, TransactionTemplate transaction, JsonMapper json,
			RetrievalProperties properties) {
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
			return load(new ArrayList<>(ordered), vector, exact, foundBy);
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
		return kept;
	}

	private Document toDocument(ResultSet rs, Map<String, List<String>> foundBy) throws SQLException {
		Map<String, Object> metadata = new HashMap<>(this.json.readValue(rs.getString("metadata"), new TypeReference<Map<String, Object>>() {
		}));
		String id = rs.getString("id");
		metadata.put(FOUND_BY, foundBy.getOrDefault(id, List.of()));
		return Document.builder().id(id).text(rs.getString("content")).metadata(metadata).score(rs.getDouble("score")).build();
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
