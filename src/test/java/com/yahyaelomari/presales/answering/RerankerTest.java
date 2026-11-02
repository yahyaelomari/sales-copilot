package com.yahyaelomari.presales.answering;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

class RerankerTest {

	@Test
	void ordersIdsByScoreHighestFirst() {
		assertThat(CrossEncoderReranker.ordered(List.of("a", "b", "c"), List.of(0.1, 0.9, 0.5))).containsExactly("b", "c", "a");
	}

	/** Downloads about 470 MB the first time, so it is off by default: REAL_RERANKER=1 mvn test -Dtest=RerankerTest */
	@Test
	@EnabledIfEnvironmentVariable(named = "REAL_RERANKER", matches = "1")
	void theRealModelPrefersTheRelevantPassageInEnglishAndFrench() {
		CrossEncoderReranker reranker = new CrossEncoderReranker(
				new RetrievalProperties(6, 0.3, 20, "cross-encoder/mmarco-mMiniLMv2-L12-H384-v1"));
		String relevant = "The controller must protect personal data against accidental loss and unauthorized access.";
		String relevantFr = "Le responsable du traitement doit protéger les données personnelles contre la perte et l'accès non autorisé.";
		String other = "The quarterly sales meeting is held in the main building on Tuesday afternoon.";

		List<Double> english = reranker.scores("How must personal data be protected?", List.of(relevant, other));
		List<Double> french = reranker.scores("Comment protéger les données personnelles ?", List.of(relevantFr, other));
		List<Double> cross = reranker.scores("How must personal data be protected?", List.of(relevantFr, other));

		assertThat(english.get(0)).isGreaterThan(english.get(1));
		assertThat(french.get(0)).isGreaterThan(french.get(1));
		assertThat(cross.get(0)).isGreaterThan(cross.get(1));
	}

}
