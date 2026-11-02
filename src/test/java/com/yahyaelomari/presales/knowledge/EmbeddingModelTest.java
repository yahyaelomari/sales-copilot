package com.yahyaelomari.presales.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class EmbeddingModelTest {

	private static final String ENDING_A = " The cat sat quietly on the warm kitchen floor all afternoon.";

	private static final String ENDING_B = " Quarterly bank revenue grew because of new mortgage lending.";

	@Autowired
	EmbeddingModel model;

	@Test
	void producesTheDimensionsTheTableExpects() {
		assertThat(this.model.dimensions()).isEqualTo(384);
	}

	@Test
	void sameTextAlwaysGivesTheSameVector() {
		assertThat(this.model.embed("Store card data securely")).isEqualTo(this.model.embed("Store card data securely"));
	}

	/** With the shipped default, text after token 128 would be ignored and this test would fail. */
	@Test
	void textAfterToken128StillCounts() {
		String prefix = repeat(200);
		assertThat(this.model.embed(prefix + ENDING_A)).isNotEqualTo(this.model.embed(prefix + ENDING_B));
	}

	/** Pins the real limit: chunks must stay under it, or their end is silently lost. */
	@Test
	void textAfterToken256IsIgnored() {
		String prefix = repeat(260);
		assertThat(this.model.embed(prefix + ENDING_A)).isEqualTo(this.model.embed(prefix + ENDING_B));
	}

	private static String repeat(int words) {
		return "security ".repeat(words);
	}

}
