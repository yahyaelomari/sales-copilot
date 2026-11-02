package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ChunkerTest {

	private static ModelTokenCounter tokens;

	private static Chunker chunker;

	@BeforeAll
	static void setUp() throws IOException {
		tokens = new ModelTokenCounter();
		chunker = new Chunker(tokens);
	}

	@Test
	void aShortSectionStaysWholeUnderItsHeader() {
		assertThat(chunker.chunk("MASVS-STORAGE-1", "The app securely stores sensitive data.", 0))
			.containsExactly("MASVS-STORAGE-1\nThe app securely stores sensitive data.");
	}

	@Test
	void countsMoreThanTheShippedTruncationLimit() {
		assertThat(tokens.count("security ".repeat(400))).isEqualTo(400);
	}

	@Test
	void everyChunkFitsWhatTheModelReads() {
		String body = "Sensitive data must be encrypted before it reaches the disk. ".repeat(300);

		List<String> chunks = chunker.chunk("Header", body, 30);

		assertThat(chunks.size()).isGreaterThan(5);
		assertThat(chunks).allSatisfy(c -> {
			assertThat(c).startsWith("Header\n");
			assertThat(tokens.count(c)).isLessThanOrEqualTo(Chunker.MAX_TOKENS);
		});
	}

	@Test
	void packsParagraphsWithoutSplittingThemWhenTheyFit() {
		String first = "Alpha sentence one. ".repeat(25).strip();
		String second = "Beta sentence two. ".repeat(25).strip();
		String third = "Gamma sentence three. ".repeat(25).strip();

		List<String> chunks = chunker.chunk("H", first + "\n\n" + second + "\n\n" + third, 0);

		assertThat(chunks).hasSize(2);
		assertThat(chunks.get(0)).contains("Alpha").contains("Beta").doesNotContain("Gamma");
		assertThat(chunks.get(1)).contains("Gamma").doesNotContain("Alpha");
	}

	@Test
	void overlapRepeatsTheEndOfThePreviousChunk() {
		StringBuilder body = new StringBuilder();
		for (int i = 0; i < 400; i++) {
			body.append("word").append(i).append(". ");
		}

		List<String> chunks = chunker.chunk("H", body.toString(), 20);

		String[] firstWords = chunks.get(0).split("\\s+");
		assertThat(chunks.get(1)).contains(firstWords[firstWords.length - 1]);
	}

	@Test
	void noTextIsLost() {
		StringBuilder body = new StringBuilder();
		for (int i = 0; i < 500; i++) {
			body.append("marker").append(i).append(" is a fact. ");
		}

		String all = String.join(" ", chunker.chunk("H", body.toString(), 0));

		for (int i = 0; i < 500; i++) {
			assertThat(all).contains("marker" + i + " ");
		}
	}

	@Test
	void aSentenceWithNoPunctuationIsStillCut() {
		assertThat(chunker.chunk("H", "word ".repeat(1000), 0))
			.allSatisfy(c -> assertThat(tokens.count(c)).isLessThanOrEqualTo(Chunker.MAX_TOKENS));
	}

	@Test
	void aHugeUnbrokenStringStaysUnderTheLimit() {
		assertThat(chunker.chunk("H", "a1b2c3".repeat(5000), 0))
			.allSatisfy(c -> assertThat(tokens.count(c)).isLessThanOrEqualTo(Chunker.MAX_TOKENS));
	}

	@Test
	void aHeaderThatLeavesNoRoomIsRefused() {
		assertThatThrownBy(() -> chunker.chunk("word ".repeat(300), "body", 0))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
