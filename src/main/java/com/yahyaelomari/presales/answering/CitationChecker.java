package com.yahyaelomari.presales.answering;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks citations with code, because a model can write one that does not exist. It proves a
 * citation points to a passage we really sent, not that the passage supports the sentence.
 */
final class CitationChecker {

	private static final Pattern GROUP = Pattern.compile("\\[(S\\d+(?:\\s*,\\s*S\\d+)*)\\]");

	private static final Pattern ID = Pattern.compile("S\\d+");

	// After . ! ? or a closing citation, before a capital letter or digit. "v4.0.1" and "e.g. this" stay whole.
	private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?\\]])\\s+(?=[A-Z0-9])|\\n+");

	// Saying the sources are silent is the honest thing to do, and there is nothing to cite for it.
	private static final Pattern SOURCES_ARE_SILENT = Pattern.compile(
			"(?i).*\\b(sources?|extraits?|documents?)\\b.*\\b(do not|don't|does not|doesn't|no|not|ne|pas|aucune?)\\b.*");

	// "1." alone is the number of a list item, cut off from its text by the sentence split.
	private static final Pattern LIST_NUMBER = Pattern.compile("\\d{1,3}[.)]");

	// A section title such as PAIN or COMPETITION AND CURRENT TOOLS states nothing by itself.
	private static final Pattern SECTION_TITLE = Pattern.compile("[\\p{Lu}\\p{N} &/,-]{3,60}");

	private CitationChecker() {
	}

	record Result(Set<String> cited, Set<String> unknown, List<String> uncitedSentences) {

		boolean verified() {
			return !this.cited.isEmpty() && this.unknown.isEmpty() && this.uncitedSentences.isEmpty();
		}

	}

	static Result check(String answer, Set<String> sentIds) {
		Set<String> cited = new LinkedHashSet<>();
		Set<String> unknown = new LinkedHashSet<>();
		Matcher groups = GROUP.matcher(answer);
		while (groups.find()) {
			Matcher ids = ID.matcher(groups.group(1));
			while (ids.find()) {
				(sentIds.contains(ids.group()) ? cited : unknown).add(ids.group());
			}
		}
		List<String> uncited = new ArrayList<>();
		for (String sentence : SENTENCE_END.split(answer)) {
			String text = sentence.strip();
			// A line ending in ":" introduces a list, and states nothing by itself.
			if (!text.isEmpty() && !text.endsWith(":") && !GROUP.matcher(text).find()
					&& !SOURCES_ARE_SILENT.matcher(text).matches() && !SECTION_TITLE.matcher(text).matches() && !LIST_NUMBER.matcher(text).matches()) {
				uncited.add(text);
			}
		}
		return new Result(cited, unknown, uncited);
	}

}
