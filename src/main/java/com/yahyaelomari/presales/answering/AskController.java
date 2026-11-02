package com.yahyaelomari.presales.answering;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AskController {

	private static final int MAX_QUESTION_CHARS = 4000;

	private final AnswerService answers;

	public AskController(AnswerService answers) {
		this.answers = answers;
	}

	public record Question(String question) {
	}

	@PostMapping("/api/ask")
	public ResponseEntity<AnswerService.Answer> ask(@RequestBody Question body) {
		String question = body.question();
		if (question == null || question.isBlank() || question.length() > MAX_QUESTION_CHARS) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"question is required, up to " + MAX_QUESTION_CHARS + " characters");
		}
		AnswerService.Answer answer = this.answers.answer(question);
		HttpStatus status = (answer.status() == AnswerService.Status.MODEL_UNAVAILABLE) ? HttpStatus.SERVICE_UNAVAILABLE
				: HttpStatus.OK;
		return ResponseEntity.status(status).body(answer);
	}

}
