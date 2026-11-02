package com.yahyaelomari.presales.ingest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Removes what a PDF repeats on every page, and joins lines broken by the page layout. */
final class PdfTextCleaner {

	private static final Pattern DIGITS = Pattern.compile("\\d+");

	private static final Pattern PAGE_NUMBER = Pattern.compile("^\\s*\\d{1,4}\\s*$");

	// Digits are ignored when spotting repeats, so "Article 23" and "Article 24" would look like a footer.
	private static final Pattern STRUCTURE = Pattern.compile("(?i)^\\s*(article|chapitre|titre|section|chapter|requirement|appendix)\\b.*");

	private PdfTextCleaner() {
	}

	/** Lines found on a good share of pages are headers or footers, whatever the page number in them. */
	static List<String> removeRepeatedLines(List<String> pages) {
		Map<String, Integer> seen = new HashMap<>();
		for (String page : pages) {
			Set<String> lines = new HashSet<>();
			for (String line : page.split("\\R")) {
				lines.add(normalized(line));
			}
			lines.forEach(line -> seen.merge(line, 1, Integer::sum));
		}
		int threshold = Math.max(3, pages.size() / 5);
		List<String> cleaned = new ArrayList<>();
		for (String page : pages) {
			List<String> kept = new ArrayList<>();
			for (String line : page.split("\\R")) {
				String key = normalized(line);
				boolean repeated = !key.isEmpty() && seen.getOrDefault(key, 0) >= threshold
						&& !STRUCTURE.matcher(line).matches();
				if (!repeated && !PAGE_NUMBER.matcher(line).matches()) {
					kept.add(line);
				}
			}
			cleaned.add(String.join("\n", kept));
		}
		return cleaned;
	}

	/** Joins wrapped lines, keeps the words hyphenated at a line end whole. */
	static String joinLines(String text) {
		return text.replace(' ', ' ')
			.replaceAll("(\\p{L})-\\s*\\n\\s*(\\p{Ll})", "$1$2")
			.replaceAll("[ \\t]*\\n[ \\t]*", " ")
			.replaceAll(" {2,}", " ")
			.strip();
	}

	private static String normalized(String line) {
		return DIGITS.matcher(line.strip()).replaceAll("#");
	}

}
