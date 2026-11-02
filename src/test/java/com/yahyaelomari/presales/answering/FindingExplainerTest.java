package com.yahyaelomari.presales.answering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.yahyaelomari.presales.claude.ClaudeCliException;

/** Real table, real SQL and real embeddings. Only the model's text is scripted. */
@SpringBootTest
@ActiveProfiles("test")
class FindingExplainerTest {

	private static final String GOOD = """
			DEVELOPER: The app keeps data in cleartext [S1]. Move it to the Keystore [S1].
			CISO: This relates to MASVS-STORAGE-1 and CWE-312 [S2].
			BUSINESS: A lost phone can expose customer data [S1].
			""";

	@MockitoBean
	ChatModel chatModel;

	@Autowired
	FindingExplainer explainer;

	@Autowired
	VectorStore vectorStore;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void citedTexts() {
		this.jdbc.execute("TRUNCATE vector_store");
		add("MASVS-STORAGE-1: The app securely stores sensitive data.", Map.of("source", "OWASP MASVS", "item_id", "MASVS-STORAGE-1"));
		add("CWE-312: Cleartext Storage of Sensitive Information.", Map.of("source", "MITRE CWE", "item_id", "CWE-312"));
		add("PCI DSS | Requirement 3.5.1\nPAN is rendered unreadable anywhere it is stored.", Map.of("source", "PCI DSS v4.0.1", "section", "Requirement 3.5.1"));
		add("Moroccan law 09-08 | Article 23\nLe responsable doit protéger les données.", Map.of("source", "Moroccan law 09-08", "section", "Article 23"));
		add("Art. 32 GDPR Security of processing.", Map.of("source", "GDPR", "url", "https://gdpr-info.eu/art-32-gdpr/"));
	}

	@Test
	void givesThreeVoicesBuiltOnTheTableFacts() {
		modelSays(GOOD);

		FindingExplainer.Explanation result = this.explainer.explain("INSECURE_STORAGE", null);

		assertThat(result.status()).isEqualTo(FindingExplainer.Status.VERIFIED);
		assertThat(result.mapping().masvs()).isEqualTo("MASVS-STORAGE-1");
		assertThat(result.developer()).contains("Keystore");
		assertThat(result.ciso()).contains("CWE-312");
		assertThat(result.business()).contains("lost phone");
		assertThat(result.sources().getFirst().source()).isEqualTo("Reviewed mapping table");
		assertThat(result.sources()).extracting(AnswerService.Source::source)
			.contains("OWASP MASVS", "MITRE CWE", "PCI DSS v4.0.1", "Moroccan law 09-08");
	}

	@Test
	void theModelReceivesTheFactsAndExactCitedTextsInTags() {
		modelSays(GOOD);

		this.explainer.explain("cleartext-storage", null);

		ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
		verify(this.chatModel).call(prompt.capture());
		String user = prompt.getValue().getInstructions().get(1).getText();
		assertThat(user).contains("<source id=\"S1\">\nFinding: Sensitive data stored in cleartext", "Control: MASVS-STORAGE-1",
				"PAN is rendered unreadable", "Le responsable doit protéger", "<finding>\ncleartext-storage\n</finding>");
		assertThat(prompt.getValue().getInstructions().get(0).getText()).contains("Never say it violates");
	}

	@Test
	void aScannerSeverityReplacesTheTableDefaultAndSaysSo() {
		modelSays(GOOD);

		this.explainer.explain("cleartext-storage", "Critical");

		ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
		verify(this.chatModel).call(prompt.capture());
		assertThat(prompt.getValue().getInstructions().get(1).getText()).contains("Severity: Critical (from the scanner)");
	}

	@Test
	void anUnmappedFindingIsNotExplainedAndTheModelIsNotCalled() {
		FindingExplainer.Explanation result = this.explainer.explain("Quantum sprocket misalignment", null);

		assertThat(result.status()).isEqualTo(FindingExplainer.Status.UNMAPPED);
		assertThat(result.mapping()).isNull();
		assertThat(result.problems().toString()).contains("no control or regulation is claimed");
		verify(this.chatModel, never()).call(any(Prompt.class));
	}

	@Test
	void aFakeCitationInAnyVoiceFailsTheCheck() {
		modelSays(GOOD.replace("A lost phone can expose customer data [S1]", "A lost phone can expose customer data [S77]"));

		FindingExplainer.Explanation result = this.explainer.explain("cleartext-storage", null);

		assertThat(result.status()).isEqualTo(FindingExplainer.Status.UNVERIFIED);
		assertThat(result.problems().toString()).contains("S77");
	}

	@Test
	void aMissingVoiceFailsTheCheck() {
		modelSays("DEVELOPER: Fix it [S1].\nCISO: Control failed [S2].");

		FindingExplainer.Explanation result = this.explainer.explain("cleartext-storage", null);

		assertThat(result.status()).isEqualTo(FindingExplainer.Status.UNVERIFIED);
		assertThat(result.problems()).contains("Missing section: BUSINESS");
	}

	@Test
	void whenTheModelFailsTheFactsStillComeBack() {
		when(this.chatModel.call(any(Prompt.class))).thenThrow(new ClaudeCliException("You have hit your limit"));

		FindingExplainer.Explanation result = this.explainer.explain("cleartext-storage", null);

		assertThat(result.status()).isEqualTo(FindingExplainer.Status.MODEL_UNAVAILABLE);
		assertThat(result.mapping().cwe()).isEqualTo("CWE-312");
		assertThat(result.sources()).isNotEmpty();
	}

	@Test
	void readsTheSectionsWithMarkdownOrPlainTitles() {
		assertThat(FindingExplainer.sections("## DEVELOPER\nA.\n**CISO:** B.\nBUSINESS: C.")).containsEntry("DEVELOPER", "A.")
			.containsEntry("CISO", "B.")
			.containsEntry("BUSINESS", "C.");
	}

	private void modelSays(String text) {
		when(this.chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
	}

	private void add(String text, Map<String, Object> metadata) {
		Map<String, Object> full = new java.util.HashMap<>(metadata);
		full.put("collection", "domain");
		this.vectorStore.add(List.of(new Document(text, full)));
	}

}
