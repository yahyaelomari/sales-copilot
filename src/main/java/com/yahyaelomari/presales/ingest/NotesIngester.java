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

import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.knowledge.KnowledgeCollection;

/** Loads the short industry notes, written for this project and reviewed by hand. */
@Component
public class NotesIngester {

	private final Chunker chunker;

	private final ChunkStore store;

	public NotesIngester(Chunker chunker, ChunkStore store) {
		this.chunker = chunker;
		this.store = store;
	}

	int ingest(Path folder) throws IOException {
		int total = 0;
		List<Path> files;
		try (Stream<Path> paths = Files.list(folder)) {
			files = paths.filter(p -> p.toString().endsWith(".md")).sorted().toList();
		}
		for (Path file : files) {
			String content = Files.readString(file, StandardCharsets.UTF_8);
			WebIngester.ParsedPage page = WebIngester.parse(content, file.getFileName().toString());
			List<ChunkStore.Chunk> chunks = new ArrayList<>();
			for (WebIngester.Section section : page.sections()) {
				String header = page.title() + ((section.title() != null) ? " | " + section.title() : "");
				for (String text : this.chunker.chunk(header, section.text(), 0)) {
					Map<String, Object> metadata = new HashMap<>();
					metadata.put("collection", KnowledgeCollection.CUSTOMERS.key());
					metadata.put("source", "Own industry notes (draft)");
					metadata.put("title", page.title());
					if (section.title() != null) {
						metadata.put("section", section.title());
					}
					chunks.add(new ChunkStore.Chunk(text, metadata));
				}
			}
			this.store.replace("notes/" + file.getFileName(), chunks);
			total += chunks.size();
		}
		return total;
	}

}
