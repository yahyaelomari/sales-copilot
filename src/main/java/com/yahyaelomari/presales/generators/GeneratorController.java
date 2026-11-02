package com.yahyaelomari.presales.generators;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class GeneratorController {

	private static final int MAX_INPUT_CHARS = 4000;

	private final GeneratorService generators;

	public GeneratorController(GeneratorService generators) {
		this.generators = generators;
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

	private ResponseEntity<GeneratorService.Generated> run(GeneratorKind kind, Input input) {
		if (input.text() == null || input.text().isBlank() || input.text().length() > MAX_INPUT_CHARS) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "text is required, up to " + MAX_INPUT_CHARS + " characters");
		}
		GeneratorService.Generated generated = this.generators.generate(kind, input.text());
		HttpStatus status = (generated.status() == GeneratorService.Status.MODEL_UNAVAILABLE) ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.OK;
		return ResponseEntity.status(status).body(generated);
	}

}
