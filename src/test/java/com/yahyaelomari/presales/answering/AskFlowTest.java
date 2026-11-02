package com.yahyaelomari.presales.answering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.yahyaelomari.presales.claude.ClaudeCliException;

import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real HTTP, real embeddings and real Postgres. Only the model is scripted, to force each outcome. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AskFlowTest {

	private static final String CONTROL = "The app securely stores sensitive data on the device.";

	@MockitoBean
	ChatModel chatModel;

	@Autowired
	VectorStore vectorStore;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	JsonMapper json;

	@LocalServerPort
	int port;

	@BeforeEach
	void oneDocument() {
		this.jdbc.execute("TRUNCATE vector_store");
		this.vectorStore.add(List.of(new Document(CONTROL, Map.of("collection", "domain", "source", "MASVS-STORAGE-1"))));
	}

	@Test
	void aRealCitationIsVerifiedAndNamesItsSource() throws Exception {
		modelAnswers("Apps must store sensitive data securely [S1].");

		JsonNode answer = ask("How should sensitive data be stored?", 200);

		assertThat(answer.path("status").asString()).isEqualTo("VERIFIED");
		assertThat(answer.path("answer").asString()).contains("[S1]");
		JsonNode source = answer.path("sources").get(0);
		assertThat(source.path("id").asString()).isEqualTo("S1");
		assertThat(source.path("source").asString()).isEqualTo("MASVS-STORAGE-1");
		assertThat(source.path("cited").asBoolean()).isTrue();
		assertThat(source.path("text").asString()).isEqualTo(CONTROL);
	}

	@Test
	void theModelReceivesTheRetrievedPassageInTags() throws Exception {
		modelAnswers("Stored securely [S1].");

		ask("How should sensitive data be stored?", 200);

		ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
		verify(this.chatModel).call(prompt.capture());
		assertThat(prompt.getValue().getInstructions().get(1).getText()).contains("<source id=\"S1\">\n" + CONTROL);
	}

	@Test
	void aFakeCitationIsNotVerified() throws Exception {
		modelAnswers("Apps must store sensitive data securely [S9].");

		JsonNode answer = ask("How should sensitive data be stored?", 200);

		assertThat(answer.path("status").asString()).isEqualTo("UNVERIFIED");
		assertThat(answer.path("problems").toString()).contains("never sent: S9");
		assertThat(answer.path("sources").get(0).path("cited").asBoolean()).isFalse();
	}

	@Test
	void anUncitedClaimIsNotVerified() throws Exception {
		modelAnswers("Store it securely [S1]. It also prevents all breaches.");

		JsonNode answer = ask("How should sensitive data be stored?", 200);

		assertThat(answer.path("status").asString()).isEqualTo("UNVERIFIED");
		assertThat(answer.path("problems").toString()).contains("It also prevents all breaches.");
	}

	@Test
	void nothingRelevantMeansNotFoundWithoutCallingTheModel() throws Exception {
		JsonNode answer = ask("What is a good recipe for chocolate cake with almonds?", 200);

		assertThat(answer.path("status").asString()).isEqualTo("NOT_FOUND");
		assertThat(answer.path("answer").asString()).isEqualTo("Not found in the sources.");
		verify(this.chatModel, never()).call(any(Prompt.class));
	}

	@Test
	void theModelCanSayNotFound() throws Exception {
		modelAnswers("NOT_FOUND");

		JsonNode answer = ask("How should sensitive data be stored?", 200);

		assertThat(answer.path("status").asString()).isEqualTo("NOT_FOUND");
		assertThat(answer.path("answer").asString()).isEqualTo("Not found in the sources.");
	}

	@Test
	void whenTheModelFailsTheSourcesStillComeBack() throws Exception {
		when(this.chatModel.call(any(Prompt.class))).thenThrow(new ClaudeCliException("You have hit your limit"));

		JsonNode answer = ask("How should sensitive data be stored?", 503);

		assertThat(answer.path("status").asString()).isEqualTo("MODEL_UNAVAILABLE");
		assertThat(answer.path("problems").toString()).contains("You have hit your limit");
		assertThat(answer.path("sources").get(0).path("source").asString()).isEqualTo("MASVS-STORAGE-1");
	}

	@Test
	void theCollectionFilterIsApplied() throws Exception {
		modelAnswers("NOT_FOUND");

		HttpResponse<String> response = post(Map.of("question", "How should sensitive data be stored?", "collections", List.of("product")));

		assertThat(this.json.readTree(response.body()).path("sources").isEmpty()).isTrue();
		verify(this.chatModel, never()).call(any(Prompt.class));
	}

	@Test
	void anUnknownCollectionIsRejected() throws Exception {
		assertThat(post(Map.of("question", "x", "collections", List.of("secrets"))).statusCode()).isEqualTo(400);
	}

	@Test
	void streamingSendsSourcesThenPiecesThenTheCheckedAnswer() throws Exception {
		when(this.chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk("Store it "), chunk("securely [S1]."), chunk("")));

		String body = stream("How should sensitive data be stored?");

		assertThat(body.indexOf("event:sources")).isLessThan(body.indexOf("event:delta"));
		assertThat(body.indexOf("event:delta")).isLessThan(body.indexOf("event:done"));
		assertThat(body).contains("MASVS-STORAGE-1", "Store it ", "\"status\":\"VERIFIED\"");
	}

	@Test
	void streamingHidesTheRefusalMarker() throws Exception {
		when(this.chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk("NOT_"), chunk("FOUND")));

		String body = stream("How should sensitive data be stored?");

		assertThat(body).doesNotContain("event:delta").contains("\"status\":\"NOT_FOUND\"", "Not found in the sources.");
	}

	@Test
	void streamingReportsAModelFailureWithTheSources() throws Exception {
		when(this.chatModel.stream(any(Prompt.class))).thenReturn(Flux.error(new ClaudeCliException("You have hit your limit")));

		String body = stream("How should sensitive data be stored?");

		assertThat(body).contains("MODEL_UNAVAILABLE", "You have hit your limit", "MASVS-STORAGE-1");
	}

	@Test
	void streamingAnUnrelatedQuestionNeverCallsTheModel() throws Exception {
		String body = stream("What is a good recipe for chocolate cake with almonds?");

		assertThat(body).contains("\"status\":\"NOT_FOUND\"");
		verify(this.chatModel, never()).stream(any(Prompt.class));
	}

	@Test
	void searchShowsWhatWouldBeRetrievedWithoutTheModel() throws Exception {
		HttpResponse<String> response = get("/api/search?q=sensitive%20data%20stored");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("MASVS-STORAGE-1", "foundBy");
		verify(this.chatModel, never()).call(any(Prompt.class));
	}

	@Test
	void nothingCanWriteToTheKnowledgeBaseOverHttp() throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/api/passages"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString("{}"))
			.build();
		try (HttpClient http = HttpClient.newHttpClient()) {
			assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(404);
		}
	}

	@Test
	void rejectsABadQuestion() throws Exception {
		assertThat(post(Map.of("question", "  ")).statusCode()).isEqualTo(400);
		assertThat(post(Map.of("question", "x".repeat(4001))).statusCode()).isEqualTo(400);
		assertThat(post(Map.of()).statusCode()).isEqualTo(400);
	}

	private void modelAnswers(String text) {
		when(this.chatModel.call(any(Prompt.class)))
			.thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
	}

	private JsonNode ask(String question, int expectedStatus) throws Exception {
		HttpResponse<String> response = post(Map.of("question", question));
		assertThat(response.statusCode()).isEqualTo(expectedStatus);
		return this.json.readTree(response.body());
	}

	private static ChatResponse chunk(String text) {
		return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
	}

	private String stream(String question) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/api/ask/stream"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(this.json.writeValueAsString(Map.of("question", question))))
			.build();
		try (HttpClient http = HttpClient.newHttpClient()) {
			return http.send(request, HttpResponse.BodyHandlers.ofString()).body();
		}
	}

	private HttpResponse<String> get(String path) throws Exception {
		try (HttpClient http = HttpClient.newHttpClient()) {
			return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + path)).build(),
					HttpResponse.BodyHandlers.ofString());
		}
	}

	private HttpResponse<String> post(Map<String, ?> body) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/api/ask"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(this.json.writeValueAsString(body)))
			.build();
		try (HttpClient http = HttpClient.newHttpClient()) {
			return http.send(request, HttpResponse.BodyHandlers.ofString());
		}
	}

}
