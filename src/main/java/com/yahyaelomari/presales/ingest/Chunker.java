package com.yahyaelomari.presales.ingest;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

/**
 * Cuts one section of a document into chunks that the embedding model reads in full. It packs
 * whole paragraphs, then sentences, and only cuts between words as a last resort. Each chunk
 * starts with a header, so it keeps its meaning when read alone.
 */
@Component
public class Chunker {

	/** The model reads 256 tokens, two of them its own start and end markers. */
	public static final int MAX_TOKENS = 250;

	private final ModelTokenCounter tokens;

	public Chunker(ModelTokenCounter tokens) {
		this.tokens = tokens;
	}

	public List<String> chunk(String header, String body, int overlapTokens) {
		int budget = MAX_TOKENS - this.tokens.count(header) - 1;
		if (budget <= overlapTokens) {
			throw new IllegalArgumentException("Header too long for a chunk: " + header);
		}
		List<String> chunks = new ArrayList<>();
		String current = "";
		for (String piece : pieces(body, budget)) {
			String joined = current.isEmpty() ? piece : current + " " + piece;
			if (this.tokens.count(joined) <= budget) {
				current = joined;
				continue;
			}
			chunks.add(header + "\n" + current);
			String overlap = trailingWords(current, overlapTokens);
			String seeded = overlap.isEmpty() ? piece : overlap + " " + piece;
			current = (this.tokens.count(seeded) <= budget) ? seeded : piece;
		}
		if (!current.isBlank()) {
			chunks.add(header + "\n" + current);
		}
		return chunks;
	}

	private List<String> pieces(String body, int budget) {
		List<String> pieces = new ArrayList<>();
		for (String paragraph : body.split("\\n\\s*\\n")) {
			String text = paragraph.strip();
			if (text.isEmpty()) {
				continue;
			}
			if (this.tokens.count(text) <= budget) {
				pieces.add(text);
				continue;
			}
			for (String sentence : text.split("(?<=[.!?])\\s+")) {
				if (this.tokens.count(sentence) <= budget) {
					pieces.add(sentence);
				}
				else {
					pieces.addAll(splitWords(sentence, budget));
				}
			}
		}
		return pieces;
	}

	private List<String> splitWords(String text, int budget) {
		List<String> parts = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		for (String word : text.split("\\s+")) {
			String joined = current.isEmpty() ? word : current + " " + word;
			if (this.tokens.count(joined) <= budget) {
				current = new StringBuilder(joined);
			}
			else {
				if (!current.isEmpty()) {
					parts.add(current.toString());
				}
				// One "word" over the budget, like a long hash: cut it, it is noise anyway.
				current = new StringBuilder(word.substring(0, Math.min(word.length(), budget)));
			}
		}
		if (!current.isEmpty()) {
			parts.add(current.toString());
		}
		return parts;
	}

	private String trailingWords(String text, int maxTokens) {
		if (maxTokens <= 0) {
			return "";
		}
		String[] words = text.split("\\s+");
		String overlap = "";
		for (int i = words.length - 1; i >= 0; i--) {
			String candidate = overlap.isEmpty() ? words[i] : words[i] + " " + overlap;
			if (this.tokens.count(candidate) > maxTokens) {
				break;
			}
			overlap = candidate;
		}
		return overlap;
	}

}
