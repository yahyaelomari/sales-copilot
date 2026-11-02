package com.yahyaelomari.presales.answering;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.stereotype.Service;

import com.yahyaelomari.presales.claude.ClaudeCliException;

import reactor.core.Disposable;
import reactor.core.Disposables;

/** The whole RAG loop: retrieve, build the prompt, call the model, check the citations. */
@Service
public class AnswerService {

	static final String NOT_FOUND_TEXT = "Not found in the sources.";

	public enum Status {

		/** Every sentence cites a passage that was really sent. */
		VERIFIED,
		/** The model wrote an answer, but a citation is unknown or missing. Do not trust it. */
		UNVERIFIED,
		/** Nothing relevant was retrieved, or the model said the sources do not answer. */
		NOT_FOUND,
		/** The model could not be reached. The retrieved sources are still returned. */
		MODEL_UNAVAILABLE

	}

	public record Source(String id, String text, String collection, String source, String title, String section,
			String itemId, String url, Integer page, Integer pageEnd, double score, boolean cited, List<String> foundBy) {
	}

	public record Answer(Status status, String answer, List<Source> sources, List<String> problems) {
	}

	private final DocumentRetriever retriever;

	private final ChatModel chatModel;

	public AnswerService(DocumentRetriever retriever, ChatModel chatModel) {
		this.retriever = retriever;
		this.chatModel = chatModel;
	}

	/** Called as a streamed answer progresses. */
	public interface StreamListener {

		void sources(List<Source> sources);

		void delta(String text);

		void done(Answer answer);

	}

	public record StreamHandle(Disposable subscription) {
	}

	/** Sources go out first, so the user has something to read while the model starts. */
	public StreamHandle stream(String question, List<String> collections, StreamListener listener) {
		List<Document> documents = retrieve(question, collections);
		if (documents.isEmpty()) {
			listener.sources(List.of());
			listener.done(new Answer(Status.NOT_FOUND, NOT_FOUND_TEXT, List.of(), List.of()));
			return new StreamHandle(Disposables.disposed());
		}
		listener.sources(sources(documents, Set.of()));
		StringBuilder text = new StringBuilder();
		Disposable subscription = this.chatModel.stream(AnswerPrompt.build(question, documents)).subscribe(chunk -> {
			String delta = chunk.getResult().getOutput().getText();
			if (delta != null && !delta.isEmpty()) {
				text.append(delta);
				// The refusal marker is for the code, so it is never shown as it arrives.
				if (!AnswerPrompt.NOT_FOUND_MARKER.startsWith(text.toString().strip())) {
					listener.delta(delta);
				}
			}
		}, error -> listener.done(unavailable(error, documents)), () -> listener.done(checked(text.toString().strip(), documents)));
		return new StreamHandle(subscription);
	}

	/** Retrieval only, with no model call. */
	public List<Source> search(String question, List<String> collections) {
		return sources(retrieve(question, collections), Set.of());
	}

	public Answer answer(String question, List<String> collections) {
		List<Document> documents = retrieve(question, collections);
		if (documents.isEmpty()) {
			// Nothing to ground an answer on, so the model is not even called.
			return new Answer(Status.NOT_FOUND, NOT_FOUND_TEXT, List.of(), List.of());
		}

		String text;
		try {
			Generation result = this.chatModel.call(AnswerPrompt.build(question, documents)).getResult();
			text = result.getOutput().getText().strip();
		}
		catch (ClaudeCliException ex) {
			return unavailable(ex, documents);
		}
		return checked(text, documents);
	}

	private List<Document> retrieve(String question, List<String> collections) {
		Map<String, Object> context = collections.isEmpty() ? Map.of() : Map.of(HybridRetriever.COLLECTIONS, collections);
		return this.retriever.retrieve(Query.builder().text(question).context(context).build());
	}

	private static Answer unavailable(Throwable error, List<Document> documents) {
		return new Answer(Status.MODEL_UNAVAILABLE, null, sources(documents, Set.of()), List.of(String.valueOf(error.getMessage())));
	}

	private static Answer checked(String text, List<Document> documents) {
		if (text.equals(AnswerPrompt.NOT_FOUND_MARKER)) {
			return new Answer(Status.NOT_FOUND, NOT_FOUND_TEXT, sources(documents, Set.of()), List.of());
		}

		Set<String> sentIds = new LinkedHashSet<>();
		for (int i = 0; i < documents.size(); i++) {
			sentIds.add(AnswerPrompt.citationId(i));
		}
		CitationChecker.Result check = CitationChecker.check(text, sentIds);
		return new Answer(check.verified() ? Status.VERIFIED : Status.UNVERIFIED, text,
				sources(documents, check.cited()), problems(check));
	}

	private static List<Source> sources(List<Document> documents, Set<String> cited) {
		List<Source> sources = new ArrayList<>();
		for (int i = 0; i < documents.size(); i++) {
			Document d = documents.get(i);
			String id = AnswerPrompt.citationId(i);
			Map<String, Object> m = d.getMetadata();
			sources.add(new Source(id, d.getText(), (String) m.get("collection"), (String) m.get("source"),
					(String) m.get("title"), (String) m.get("section"), (String) m.get("item_id"), (String) m.get("url"),
					number(m.get("page")), number(m.get(HybridRetriever.PAGE_END)), d.getScore(), cited.contains(id), foundBy(m)));
		}
		return sources;
	}

	private static Integer number(Object value) {
		return (value instanceof Number number) ? number.intValue() : null;
	}

	@SuppressWarnings("unchecked")
	private static List<String> foundBy(Map<String, Object> metadata) {
		return (metadata.get(HybridRetriever.FOUND_BY) instanceof List<?> lists) ? (List<String>) lists : List.of();
	}

	private static List<String> problems(CitationChecker.Result check) {
		List<String> problems = new ArrayList<>();
		check.unknown().forEach(id -> problems.add("Cites a source that was never sent: " + id));
		check.uncitedSentences().forEach(sentence -> problems.add("No citation: " + sentence));
		return problems;
	}

}
