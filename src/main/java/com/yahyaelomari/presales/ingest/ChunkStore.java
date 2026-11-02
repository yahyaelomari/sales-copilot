package com.yahyaelomari.presales.ingest;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Writes the chunks of one source file. IDs come from the content, so an unchanged file costs
 * nothing to ingest again, and each file is replaced whole or not at all.
 */
@Component
public class ChunkStore {

	public record Chunk(String text, Map<String, Object> metadata) {
	}

	public enum Outcome {

		ADDED, UNCHANGED

	}

	private final VectorStore vectorStore;

	private final JdbcTemplate jdbc;

	private final TransactionTemplate transaction;

	public ChunkStore(VectorStore vectorStore, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.vectorStore = vectorStore;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	public Outcome replace(String sourceKey, List<Chunk> chunks) {
		List<Document> documents = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < chunks.size(); i++) {
			Chunk chunk = chunks.get(i);
			// Postgres refuses a NUL character in text, and real PDFs contain them.
			String text = chunk.text().replace("\u0000", "");
			String id = UUID.nameUUIDFromBytes((sourceKey + "|" + i + "|" + text).getBytes(StandardCharsets.UTF_8))
				.toString();
			ids.add(id);
			Map<String, Object> metadata = new HashMap<>(chunk.metadata());
			metadata.put("source_key", sourceKey);
			metadata.put("chunk_index", i);
			documents.add(Document.builder().id(id).text(text).metadata(metadata).build());
		}
		Set<String> existing = new HashSet<>(this.jdbc.queryForList(
				"SELECT id::text FROM vector_store WHERE metadata->>'source_key' = ?", String.class, sourceKey));
		if (existing.equals(ids)) {
			return Outcome.UNCHANGED;
		}
		this.transaction.executeWithoutResult(status -> {
			this.jdbc.update("DELETE FROM vector_store WHERE metadata->>'source_key' = ?", sourceKey);
			if (!documents.isEmpty()) {
				this.vectorStore.add(documents);
			}
		});
		return Outcome.ADDED;
	}

}
