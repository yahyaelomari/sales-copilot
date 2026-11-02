package com.yahyaelomari.presales.answering;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.ai.document.Document;

/** The citation tools for other packages: tagged sources going in, checks on the text coming out. */
public final class Citations {

	private Citations() {
	}

	public record Check(boolean verified, Set<String> cited, Set<String> unknownCitations, List<String> problems) {
	}

	public static String sourceBlocks(List<Document> documents) {
		return AnswerPrompt.sourceBlocks(documents);
	}

	public static String neutralize(String text) {
		return AnswerPrompt.neutralize(text);
	}

	public static List<AnswerService.Source> sources(List<Document> documents, Set<String> cited) {
		return AnswerService.sources(documents, cited);
	}

	public static Check check(String text, List<Document> documents) {
		Set<String> sent = new LinkedHashSet<>();
		for (int i = 0; i < documents.size(); i++) {
			sent.add(AnswerPrompt.citationId(i));
		}
		CitationChecker.Result result = CitationChecker.check(text, sent);
		return new Check(result.verified(), result.cited(), result.unknown(), new ArrayList<>(AnswerService.problems(result)));
	}

}
