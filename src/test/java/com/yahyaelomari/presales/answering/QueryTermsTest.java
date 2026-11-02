package com.yahyaelomari.presales.answering;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class QueryTermsTest {

	@Test
	void findsTheIdsSecurityPeopleType() {
		assertThat(QueryTerms.ids("Is MASVS-STORAGE-1 linked to CWE-312 or CVE-2024-1234?"))
			.containsExactly("MASVS-STORAGE-1", "CWE-312", "CVE-2024-1234");
		assertThat(QueryTerms.ids("Test MASTG-TEST-0200 please")).containsExactly("MASTG-TEST-0200");
		assertThat(QueryTerms.ids("What does law 09-08 say?")).containsExactly("09-08");
		assertThat(QueryTerms.ids("PCI DSS requirement 3.5.1 and 6.2")).containsExactly("3.5.1", "6.2");
		assertThat(QueryTerms.ids("Que dit l'article  23 de la loi ?")).containsExactly("article 23");
	}

	@Test
	void plainWordsAreNotIds() {
		assertThat(QueryTerms.ids("How do I protect stored card data on a well-known phone?")).isEmpty();
	}

	@Test
	void keywordQueryDropsCommonWordsInBothLanguages() {
		assertThat(QueryTerms.keywordQuery("What does the standard say about the keystore?"))
			.isEqualTo("standard | say | about | keystore");
		assertThat(QueryTerms.keywordQuery("Que dit la loi sur le chiffrement ?")).isEqualTo("dit | loi | chiffrement");
	}

	@Test
	void hostileTextCannotReachTsQuerySyntax() {
		String query = QueryTerms.keywordQuery("x' & !(secret) | <-> :* ''; DROP TABLE vector_store;--");

		assertThat(query).matches("[\\p{L}\\p{N} |]*");
		assertThat(List.of(query.split(" \\| "))).contains("secret", "drop", "table");
	}

	@Test
	void aQuestionOfOnlyCommonWordsGivesNoKeywords() {
		assertThat(QueryTerms.keywordQuery("what is the")).isEmpty();
	}

	@Test
	void rankFusionRewardsAgreement() {
		// The worked example from the interview document: B is first in neither list, yet wins.
		List<String> fused = ReciprocalRankFusion.fuse(List.of(List.of("A", "X", "B"), List.of("C", "B")));

		assertThat(fused.getFirst()).isEqualTo("B");
		assertThat(fused).containsExactlyInAnyOrder("A", "X", "B", "C");
	}

}
