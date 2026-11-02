package com.yahyaelomari.presales.answering;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.yahyaelomari.presales.knowledge.KnowledgeCollection;

import reactor.core.Disposable;

@RestController
public class AskController {

	private static final int MAX_QUESTION_CHARS = 4000;

	private static final long STREAM_TIMEOUT_MILLIS = 300_000;

	private final AnswerService answers;

	public AskController(AnswerService answers) {
		this.answers = answers;
	}

	public record Question(String question, List<String> collections) {
	}

	@PostMapping("/api/ask")
	public ResponseEntity<AnswerService.Answer> ask(@RequestBody Question body) {
		AnswerService.Answer answer = this.answers.answer(validated(body.question()), validated(body.collections()));
		HttpStatus status = (answer.status() == AnswerService.Status.MODEL_UNAVAILABLE) ? HttpStatus.SERVICE_UNAVAILABLE
				: HttpStatus.OK;
		return ResponseEntity.status(status).body(answer);
	}

	/** Sends "sources" at once, then "delta" events, then "done" with the checked citations. */
	@PostMapping(path = "/api/ask/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter stream(@RequestBody Question body) {
		String question = validated(body.question());
		List<String> collections = validated(body.collections());
		SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
		Thread.startVirtualThread(() -> {
			try {
				AnswerService.StreamHandle handle = this.answers.stream(question, collections, new AnswerService.StreamListener() {
					@Override
					public void sources(List<AnswerService.Source> sources) {
						send(emitter, "sources", sources);
					}

					@Override
					public void delta(String text) {
						send(emitter, "delta", new Delta(text));
					}

					@Override
					public void done(AnswerService.Answer answer) {
						send(emitter, "done", answer);
						emitter.complete();
					}
				});
				// The user closed the page or pressed stop: end the CLI process too.
				Disposable subscription = handle.subscription();
				emitter.onCompletion(subscription::dispose);
				emitter.onTimeout(subscription::dispose);
				emitter.onError(ex -> subscription.dispose());
			}
			catch (RuntimeException ex) {
				emitter.completeWithError(ex);
			}
		});
		return emitter;
	}

	private record Delta(String text) {
	}

	private static void send(SseEmitter emitter, String event, Object data) {
		try {
			emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
		}
		catch (IOException | IllegalStateException ex) {
			emitter.completeWithError(ex);
		}
	}

	/** The chunks a question would retrieve, with no model call: the debugging view of a wrong answer. */
	@GetMapping("/api/search")
	public List<AnswerService.Source> search(@RequestParam String q, @RequestParam(required = false) List<String> collections) {
		return this.answers.search(validated(q), validated(collections));
	}

	private static String validated(String question) {
		if (question == null || question.isBlank() || question.length() > MAX_QUESTION_CHARS) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"question is required, up to " + MAX_QUESTION_CHARS + " characters");
		}
		return question;
	}

	private static List<String> validated(List<String> collections) {
		if (collections == null || collections.isEmpty()) {
			return List.of();
		}
		for (String collection : collections) {
			if (KnowledgeCollection.fromKey(collection).isEmpty()) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown collection");
			}
		}
		return collections;
	}

}
