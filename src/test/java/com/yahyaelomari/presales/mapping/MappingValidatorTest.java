package com.yahyaelomari.presales.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class MappingValidatorTest {

	@Autowired
	MappingValidator validator;

	@Autowired
	VectorStore vectorStore;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void empty() {
		this.jdbc.execute("TRUNCATE vector_store");
	}

	/** The check must be able to fail, or a clean result proves nothing. */
	@Test
	void reportsEveryReferenceMissingFromTheCorpus() {
		assertThat(this.validator.problems()).contains("cleartext-storage: MASVS MASVS-STORAGE-1 is not in the corpus",
				"cleartext-storage: CWE CWE-312 is not in the corpus", "cleartext-storage: PCI DSS 3.5.1 is not in the corpus",
				"cleartext-storage: Law 09-08 Article 23 is not in the corpus", "cleartext-storage: GDPR 32 is not in the corpus");
	}

	@Test
	void aPresentReferenceIsNotReported() {
		this.vectorStore.add(List.of(new Document("x", Map.of("source", "OWASP MASVS", "item_id", "MASVS-STORAGE-1", "collection", "domain"))));

		assertThat(this.validator.problems()).doesNotContain("cleartext-storage: MASVS MASVS-STORAGE-1 is not in the corpus");
	}

	@Test
	void aDeprecatedWeaknessIsReported() {
		this.vectorStore.add(List.of(new Document("x", Map.of("source", "MITRE CWE", "item_id", "CWE-312", "status", "Deprecated", "collection", "domain"))));

		assertThat(this.validator.problems()).contains("cleartext-storage: CWE-312 is deprecated in the CWE catalogue");
	}

}
