package com.yahyaelomari.presales.answering;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads a question for the two things meaning search cannot do: exact IDs and exact words. */
final class QueryTerms {

	// MASVS-STORAGE-1, CWE-312, CVE-2024-1234, MASTG-TEST-0200, law 09-08, PCI 3.5.1, Article 23
	private static final Pattern ID = Pattern
		.compile("(?<![\\p{L}\\p{N}-])(?:\\p{L}{2,}(?:-\\p{L}+)*-\\d+(?:-\\d+)*|\\d{1,2}-\\d{2}|\\d{1,2}(?:\\.\\d{1,2}){1,3})(?![\\p{L}\\p{N}-])");

	private static final Pattern ARTICLE = Pattern.compile("(?i)\\barticle\\s+\\d+\\b");

	private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

	private static final Set<String> STOP_WORDS = Set.of("a", "an", "and", "are", "as", "at", "be", "by", "can", "do", "does",
			"for", "from", "how", "i", "if", "in", "is", "it", "my", "of", "on", "or", "our", "should", "that", "the", "their",
			"there", "this", "to", "was", "we", "what", "when", "where", "which", "who", "why", "will", "with", "you", "your",
			"au", "aux", "ce", "ces", "comment", "dans", "de", "des", "du", "elle", "en", "est", "et", "il", "la", "le", "les",
			"leur", "ou", "où", "par", "pour", "que", "quel", "quelle", "quels", "quelles", "qui", "sont", "sur", "un", "une");

	private QueryTerms() {
	}

	static List<String> ids(String question) {
		Set<String> ids = new LinkedHashSet<>();
		Matcher matcher = ID.matcher(question);
		while (matcher.find()) {
			ids.add(matcher.group());
		}
		Matcher articles = ARTICLE.matcher(question);
		while (articles.find()) {
			ids.add(articles.group().replaceAll("\\s+", " "));
		}
		return new ArrayList<>(ids);
	}

	/** Any meaningful word may match, joined for to_tsquery. Only letters and digits get through. */
	static String keywordQuery(String question) {
		Set<String> words = new LinkedHashSet<>();
		Matcher matcher = WORD.matcher(question.toLowerCase(Locale.ROOT));
		while (matcher.find()) {
			String word = matcher.group();
			if (word.length() > 1 && !STOP_WORDS.contains(word)) {
				words.add(word);
			}
		}
		return String.join(" | ", words);
	}

}
