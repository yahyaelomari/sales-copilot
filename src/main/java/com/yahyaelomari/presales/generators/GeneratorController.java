package com.yahyaelomari.presales.generators;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.yahyaelomari.presales.answering.AnswerService;
import com.yahyaelomari.presales.knowledge.KnowledgeCollection;

@RestController
public class GeneratorController {

	private static final int MAX_INPUT_CHARS = 4000;

	private static final int MAX_QUESTIONS = 40;

	private final GeneratorService generators;

	private final AnswerService answers;

	public GeneratorController(GeneratorService generators, AnswerService answers) {
		this.generators = generators;
		this.answers = answers;
	}

	public record Input(String text) {
	}

	@PostMapping("/api/generate/discovery")
	public ResponseEntity<GeneratorService.Generated> discovery(@RequestBody Input input) {
		return run(GeneratorKind.DISCOVERY, input);
	}

	@PostMapping("/api/generate/objection")
	public ResponseEntity<GeneratorService.Generated> objection(@RequestBody Input input) {
		return run(GeneratorKind.OBJECTION, input);
	}

	/** A customer email. "clean" in the response has the citations removed, ready to paste. */
	@PostMapping("/api/generate/email")
	public ResponseEntity<GeneratorService.Generated> email(@RequestBody Input input) {
		return run(GeneratorKind.EMAIL, input);
	}

	public record Questionnaire(List<String> questions) {
	}

	public record QuestionnaireAnswer(String question, AnswerService.Answer answer) {
	}

	/**
	 * Security questionnaire answers from the vendor's own public pages only: a questionnaire is
	 * a written promise, so any question they do not answer comes back as not found.
	 */
	@PostMapping("/api/generate/questionnaire")
	public List<QuestionnaireAnswer> questionnaire(@RequestBody Questionnaire body) {
		if (body.questions() == null || body.questions().isEmpty() || body.questions().size() > MAX_QUESTIONS
				|| body.questions().stream().anyMatch(q -> q == null || q.isBlank() || q.length() > MAX_INPUT_CHARS)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "between 1 and " + MAX_QUESTIONS + " questions");
		}
		return body.questions()
			.stream()
			.map(q -> new QuestionnaireAnswer(q, this.answers.answer(q, List.of(KnowledgeCollection.PRODUCT.key()))))
			.toList();
	}

	private ResponseEntity<GeneratorService.Generated> run(GeneratorKind kind, Input input) {
		if (input.text() == null || input.text().isBlank() || input.text().length() > MAX_INPUT_CHARS) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "text is required, up to " + MAX_INPUT_CHARS + " characters");
		}
		GeneratorService.Generated generated = this.generators.generate(kind, input.text());
		HttpStatus status = (generated.status() == GeneratorService.Status.MODEL_UNAVAILABLE) ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.OK;
		return ResponseEntity.status(status).body(generated);
	}

}
