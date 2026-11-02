package com.yahyaelomari.presales.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

class EvaluationTest {

	/** The worked example from the interview document. */
	@Test
	void scoresHitRateAndMrr() {
		RetrievalScore score = RetrievalScore.of(List.of(1, 2, 0, 4));

		assertThat(score.hits()).isEqualTo(3);
		assertThat(score.hitRate()).isEqualTo(0.75);
		assertThat(score.mrr()).isCloseTo(0.4375, within(0.0001));
	}

	@Test
	void anEmptySetScoresZeroNotAnError() {
		assertThat(RetrievalScore.of(List.of()).hitRate()).isZero();
	}

	@Test
	void aRuleMustMatchOnEveryField() {
		EvalCase c = new EvalCase("x", "id", "q", List.of(), List.of(Map.of("source", "PCI", "section", "Requirement 1")));

		assertThat(c.matches(new Document("t", Map.of("source", "PCI", "section", "Requirement 1")))).isTrue();
		assertThat(c.matches(new Document("t", Map.of("source", "PCI", "section", "Requirement 2")))).isFalse();
	}

	@Test
	void anyRuleInTheListIsEnough() {
		EvalCase c = new EvalCase("x", "id", "q", List.of(), List.of(Map.of("item_id", "A"), Map.of("item_id", "B")));

		assertThat(c.matches(new Document("t", Map.of("item_id", "B")))).isTrue();
		assertThat(c.matches(new Document("t", Map.of("item_id", "C")))).isFalse();
	}

	@Test
	void understandsPageRangesPrefixesUrlsAndText() {
		EvalCase c = new EvalCase("x", "id", "q", List.of(),
				List.of(Map.of("source_prefix", "Mastering", "min_page", 10, "max_page", 20)));

		assertThat(c.matches(new Document("t", Map.of("source", "Mastering Sales", "page", 15)))).isTrue();
		assertThat(c.matches(new Document("t", Map.of("source", "Mastering Sales", "page", 21)))).isFalse();
		assertThat(new EvalCase("x", "id", "q", List.of(), List.of(Map.of("url", "art-33"))).matches(new Document("t", Map.of("url", "https://x/art-33-gdpr/")))).isTrue();
		assertThat(new EvalCase("x", "id", "q", List.of(), List.of(Map.of("contains", "CWE-312"))).matches(new Document("is CWE-312 here", Map.of()))).isTrue();
	}

	@Test
	void theTestSetLoadsWithAnswersAndTraps() throws Exception {
		List<EvalCase> cases = EvalCase.load();

		assertThat(cases.size()).isBetween(15, 30);
		assertThat(cases).filteredOn(EvalCase::isTrap).hasSizeGreaterThanOrEqualTo(3);
		assertThat(cases).extracting(EvalCase::id).doesNotHaveDuplicates();
	}

}
