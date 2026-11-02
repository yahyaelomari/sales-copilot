package com.yahyaelomari.presales.answering;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ExplainController {

	private static final int MAX_FINDING_CHARS = 2000;

	private static final int MAX_SCAN_FINDINGS = 2000;

	private final FindingExplainer explainer;

	private final ScanTriage triage;

	public ExplainController(FindingExplainer explainer, ScanTriage triage) {
		this.explainer = explainer;
		this.triage = triage;
	}

	/** Sorts a whole scan report through the table. No model call, so it is instant and free. */
	@PostMapping("/api/explain/triage")
	public ScanTriage.Triage triage(@RequestBody List<ScanTriage.ScanFinding> findings) {
		if (findings.size() > MAX_SCAN_FINDINGS || findings.stream().anyMatch(f -> f.title() == null || f.title().length() > MAX_FINDING_CHARS)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "up to " + MAX_SCAN_FINDINGS + " findings, each with a title");
		}
		return this.triage.triage(findings);
	}

	public record Finding(String finding, String severity) {
	}

	@PostMapping("/api/explain")
	public ResponseEntity<FindingExplainer.Explanation> explain(@RequestBody Finding body) {
		if (body.finding() == null || body.finding().isBlank() || body.finding().length() > MAX_FINDING_CHARS) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "finding is required, up to " + MAX_FINDING_CHARS + " characters");
		}
		FindingExplainer.Explanation explanation = this.explainer.explain(body.finding(), body.severity());
		HttpStatus status = (explanation.status() == FindingExplainer.Status.MODEL_UNAVAILABLE) ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.OK;
		return ResponseEntity.status(status).body(explanation);
	}

}
