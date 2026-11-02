package com.yahyaelomari.presales.answering;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** The real SQL against real Postgres. */
@SpringBootTest
@ActiveProfiles("test")
class HybridRetrieverTest {

	@Autowired
	HybridRetriever retriever;

	@Autowired
	VectorStore vectorStore;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void corpus() {
		this.jdbc.execute("TRUNCATE vector_store");
		add("MASVS-STORAGE-1: The app securely stores sensitive data on the device.", "domain", "storage-1");
		add("MASVS-STORAGE-2: The app prevents leakage of sensitive data on the device.", "domain", "storage-2");
		add("MASVS-STORAGE-10: A control about storing sensitive data on the device.", "domain", "storage-10");
		add("MASTG-TEST-0200: Files written to external storage are inspected.", "domain", "test-0200");
		add("Moroccan law 09-08 | Article 23: Le responsable doit protéger les données contre la perte.", "compliance", "law-0908");
		add("Moroccan law 05-20 | Article 8: Les infrastructures doivent déclarer les incidents de sécurité.", "compliance", "law-0520");
		add("CWE-312 Cleartext Storage of Sensitive Information in a resource accessible to another control sphere.", "domain", "cwe");
		add("Ostorlab scans mobile applications in continuous integration pipelines.", "product", "ostorlab");
	}

	@Test
	void anExactIdComesFirstEvenAgainstNearTwins() {
		assertThat(sources(ask("MASVS-STORAGE-1")).getFirst()).isEqualTo("storage-1");
		assertThat(sources(ask("MASVS-STORAGE-10")).getFirst()).isEqualTo("storage-10");
		assertThat(sources(ask("MASTG-TEST-0200")).getFirst()).isEqualTo("test-0200");
		assertThat(sources(ask("CWE-312")).getFirst()).isEqualTo("cwe");
	}

	@Test
	void anIdSelectsTheRightLawAmongSimilarOnes() {
		assertThat(sources(ask("What does law 09-08 say about security?")).getFirst()).isEqualTo("law-0908");
		assertThat(sources(ask("What does law 05-20 say about security?")).getFirst()).isEqualTo("law-0520");
	}

	@Test
	void theRequirementItselfComesBeforeThoseThatOnlyMentionIt() {
		add("PCI DSS v4.0.1 | Requirement 3.4.1\nSee also 3.5.1 about stored PAN being unreadable and sensitive.", "compliance", "mention-1");
		add("PCI DSS v4.0.1 | Requirement 3.5.1.1\nThis will replace a bullet of 3.5.1 about PAN once effective.", "compliance", "mention-2");
		this.vectorStore.add(List.of(new Document("PCI DSS v4.0.1 | Requirement 3.5.1\nPAN is rendered unreadable anywhere it is stored.",
				Map.of("collection", "compliance", "source", "the-unit", "section", "Requirement 3.5.1"))));

		Document first = ask("What does PCI DSS requirement 3.5.1 say?").getFirst();

		assertThat(first.getMetadata().get("source")).isEqualTo("the-unit");
		assertThat((List<?>) first.getMetadata().get(HybridRetriever.FOUND_BY)).asList().contains("unit");
	}

	@Test
	void anArticleIsFoundByItsNumber() {
		this.vectorStore.add(List.of(new Document("Moroccan law 09-08 | Article 23\n1. Le responsable du traitement met en oeuvre des mesures.",
				Map.of("collection", "compliance", "source", "article-23", "section", "Article 23"))));

		assertThat(sources(ask("Que dit l'article 23 de la loi 09-08 ?")).getFirst()).isEqualTo("article-23");
	}

	@Test
	void stillFindsByMeaningWithNoSharedWord() {
		assertThat(sources(ask("protect confidential information kept on a mobile phone"))).contains("storage-1");
	}

	@Test
	void saysWhichListsFoundEachChunk() {
		Document first = ask("MASVS-STORAGE-1").getFirst();

		assertThat((List<?>) first.getMetadata().get(HybridRetriever.FOUND_BY)).asList().contains("id", "meaning");
	}

	@Test
	void anUnrelatedQuestionFindsNothing() {
		assertThat(ask("What is a good recipe for chocolate cake with almonds?")).isEmpty();
	}

	@Test
	void aSharedWordAloneIsNotEnough() {
		add("Fruit salad and bananas are served at the company picnic in summer.", "customers", "picnic");

		assertThat(sources(ask("What is the capital of the picnic republic of Atlantis?"))).doesNotContain("storage-1");
	}

	@Autowired
	com.yahyaelomari.presales.ingest.ChunkStore store;

	private com.yahyaelomari.presales.ingest.ChunkStore.Chunk chunk(String text, String section, int page) {
		return new com.yahyaelomari.presales.ingest.ChunkStore.Chunk(text,
				Map.of("collection", "compliance", "source", "article", "section", section, "page", page));
	}

	@Test
	void aChunkArrivesWithItsNeighboursFromTheSameSection() {
		this.store.replace("law", List.of(chunk("Law | Article 7\nThe first part defines who the controller is.", "Article 7", 10),
				chunk("Law | Article 7\nThe zebra herd migrates north during the dry season.", "Article 7", 10),
				chunk("Law | Article 7\nThe last part sets the penalty, on the next page.", "Article 7", 11),
				chunk("Law | Article 8\nA different article about something else entirely.", "Article 8", 11)));

		Document found = ask("zebra herd migrates north during the dry season").stream()
			.filter(d -> "article".equals(d.getMetadata().get("source")))
			.findFirst()
			.orElseThrow();

		assertThat(found.getText()).startsWith("Law | Article 7\n")
			.contains("defines who the controller", "zebra herd", "sets the penalty")
			.doesNotContain("different article")
			.containsOnlyOnce("Law | Article 7");
		assertThat(found.getMetadata()).containsEntry("page", 10).containsEntry(HybridRetriever.PAGE_END, 11);
	}

	@Test
	void twoNeighbouringHitsAreNotSentTwice() {
		this.store.replace("law", List.of(chunk("Law | Article 7\nThe zebra herd migrates north in spring.", "Article 7", 10),
				chunk("Law | Article 7\nThe zebra herd migrates south in autumn.", "Article 7", 10)));

		List<Document> found = ask("zebra herd migrates").stream()
			.filter(d -> "article".equals(d.getMetadata().get("source")))
			.toList();

		assertThat(found).hasSize(1);
		assertThat(found.getFirst().getText()).contains("north", "south");
	}

	@Test
	void anIdThatIsNotInTheCorpusFindsNothingExtra() {
		List<Document> results = ask("CWE-99999 wooden furniture restoration");

		assertThat(results).allSatisfy(d -> assertThat((List<?>) d.getMetadata().get(HybridRetriever.FOUND_BY)).asList().doesNotContain("id"));
	}

	@Test
	void collectionFilterAppliesToEveryList() {
		List<String> results = sources(this.retriever.retrieve(Query.builder()
			.text("MASVS-STORAGE-1 sensitive data")
			.context(Map.of(HybridRetriever.COLLECTIONS, List.of("product")))
			.build()));

		assertThat(results).doesNotContain("storage-1", "storage-2");
	}

	/** Without iterative scan, the index finds 40 neighbours and the filter throws them all away. */
	@Test
	void aSmallCollectionIsFoundBehindAnIndexFullOfOtherChunks() {
		List<Document> filler = new ArrayList<>();
		for (int i = 0; i < 300; i++) {
			filler.add(new Document("Sensitive data on the device is stored securely, variant " + i, Map.of("collection", "playbook", "source", "filler")));
		}
		this.vectorStore.add(filler);
		this.jdbc.execute("ANALYZE vector_store");

		List<String> results = sources(this.retriever.retrieve(Query.builder()
			.text("store sensitive data on the device")
			.context(Map.of(HybridRetriever.COLLECTIONS, List.of("product", "compliance")))
			.build()));

		assertThat(results).doesNotContain("filler");
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class)).isGreaterThan(300);
	}

	@Test
	void vectorOnlyModeSkipsTheOtherLists() {
		Document first = this.retriever.retrieve(Query.builder()
			.text("MASVS-STORAGE-1")
			.context(Map.of(HybridRetriever.MODE, HybridRetriever.Mode.VECTOR_ONLY))
			.build()).getFirst();

		assertThat((List<?>) first.getMetadata().get(HybridRetriever.FOUND_BY)).asList().containsExactly("meaning");
	}

	@Test
	void hostileInputIsHarmless() {
		ask("'; DROP TABLE vector_store; -- & | !() <-> :*");

		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class)).isPositive();
	}

	@Autowired
	CrossEncoderReranker realReranker;

	@Test
	void aBrokenRerankerLeavesTheSearchOrderInPlace() throws Exception {
		CrossEncoderReranker broken = new CrossEncoderReranker(new RetrievalProperties(6, 0.3, 20, "x")) {
			@Override
			public List<Double> scores(String question, List<String> passages) {
				throw new IllegalStateException("no model");
			}
		};
		HybridRetriever withBroken = new HybridRetriever(this.embeddingModel, this.jdbc, this.transaction, this.json,
				new RetrievalProperties(6, 0.3, 20, "x"), broken);

		assertThat(sources(withBroken.retrieve(new Query("MASVS-STORAGE-1"))).getFirst()).isEqualTo("storage-1");
	}

	@Autowired
	org.springframework.ai.embedding.EmbeddingModel embeddingModel;

	@Autowired
	org.springframework.transaction.support.TransactionTemplate transaction;

	@Autowired
	tools.jackson.databind.json.JsonMapper json;

	@Test
	void personalCollectionIsNotSearchedByDefault() {
		add("My own private story about storing sensitive data on the device.", "me", "private");

		assertThat(sources(ask("storing sensitive data on the device"))).doesNotContain("private");
	}

	private List<Document> ask(String text) {
		return this.retriever.retrieve(new Query(text));
	}

	private void add(String text, String collection, String source) {
		this.vectorStore.add(List.of(new Document(text, Map.of("collection", collection, "source", source))));
	}

	private static List<String> sources(List<Document> documents) {
		return documents.stream().map(d -> (String) d.getMetadata().get("source")).toList();
	}

}
