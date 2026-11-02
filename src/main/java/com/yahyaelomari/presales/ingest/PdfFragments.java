package com.yahyaelomari.presales.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the units of a legal text in its pages: an article, or a PCI DSS requirement. A unit
 * crossing a page break gives two fragments, so each chunk can cite its exact page.
 */
final class PdfFragments {

	record Fragment(String unit, int page, String text) {
	}

	private static final Pattern ARTICLE = Pattern.compile("(?im)^\\s*(article\\s+(?:premier|\\d+(?:\\s+bis)?))\\b[ .:\\-]*");

	// "3.5.1 Text" or "3.5.1.a Examine". The first number stops at 12, the last of the requirements.
	private static final Pattern PCI = Pattern.compile("(?m)^\\s*((?:[1-9]|1[0-2])\\.\\d{1,2}(?:\\.\\d{1,2}){0,2})(?:\\.[a-z])?\\s+(?=\\S)");

	// Where the requirements begin, and the headings that end the previous requirement.
	private static final Pattern FIRST_REQUIREMENT = Pattern.compile("(?m)^\\s*Requirement 1:");

	private static final Pattern PCI_HEADING = Pattern.compile("(?m)^\\s*((?:Requirement \\d{1,2}|Appendix [A-Z]\\d?))\\s*:");

	private static final Pattern PCI_UNITS = Pattern.compile(PCI.pattern() + "|" + PCI_HEADING.pattern());

	private static final int ARTICLE_MAX_JUMP = 3;

	private PdfFragments() {
	}

	static List<Fragment> articles(List<String> pages, int firstPage) {
		return split(pages, firstPage, ARTICLE, PdfFragments::isNextArticle, unit -> capitalized(unit.replaceAll("\\s+", " ")));
	}

	/**
	 * Articles run in order. A number far ahead or behind is a footnote quoting another text,
	 * as law 09-08 does with its decree, and must not relabel what follows.
	 */
	private static boolean isNextArticle(String current, String candidate) {
		int next = articleNumber(candidate);
		if (current == null || next < 0) {
			return true;
		}
		int last = articleNumber(current);
		return last < 0 || (next >= last && next <= last + ARTICLE_MAX_JUMP);
	}

	private static int articleNumber(String unit) {
		Matcher digits = Pattern.compile("\\d+").matcher(unit);
		if (digits.find()) {
			return Integer.parseInt(digits.group());
		}
		return unit.toLowerCase().contains("premier") ? 1 : -1;
	}

	/** Numbered lines in the introduction are not requirements, so those pages get no unit. */
	static List<Fragment> requirements(List<String> pages, int firstPage) {
		int start = 0;
		while (start < pages.size() && !FIRST_REQUIREMENT.matcher(pages.get(start)).find()) {
			start++;
		}
		if (start == pages.size()) {
			start = 0;
		}
		List<Fragment> fragments = new ArrayList<>();
		for (int i = 0; i < start; i++) {
			add(fragments, null, firstPage + i, pages.get(i));
		}
		fragments.addAll(split(pages.subList(start, pages.size()), firstPage + start, PCI_UNITS, (current, next) -> true,
				unit -> Character.isDigit(unit.charAt(0)) ? "Requirement " + unit : unit));
		return fragments;
	}

	private interface Namer {

		String name(String matched);

	}

	private interface Acceptor {

		boolean accepts(String current, String candidate);

	}

	private static List<Fragment> split(List<String> pages, int firstPage, Pattern pattern, Acceptor acceptor, Namer namer) {
		List<Fragment> fragments = new ArrayList<>();
		String current = null;
		for (int i = 0; i < pages.size(); i++) {
			String page = pages.get(i);
			int pageNumber = firstPage + i;
			Matcher matcher = pattern.matcher(page);
			int cursor = 0;
			while (matcher.find()) {
				String candidate = namer.name((matcher.group(1) != null) ? matcher.group(1) : matcher.group(2));
				if (!acceptor.accepts(current, candidate)) {
					continue;
				}
				add(fragments, current, pageNumber, page.substring(cursor, matcher.start()));
				current = candidate;
				cursor = matcher.end();
			}
			add(fragments, current, pageNumber, page.substring(cursor));
		}
		return merged(fragments);
	}

	private static void add(List<Fragment> fragments, String unit, int page, String raw) {
		String text = PdfTextCleaner.joinLines(raw);
		if (!text.isEmpty()) {
			fragments.add(new Fragment(unit, page, text));
		}
	}

	// Testing procedures repeat the requirement number: same unit, same page, one fragment.
	private static List<Fragment> merged(List<Fragment> fragments) {
		List<Fragment> merged = new ArrayList<>();
		for (Fragment fragment : fragments) {
			Fragment last = merged.isEmpty() ? null : merged.getLast();
			if (last != null && last.page() == fragment.page()
					&& java.util.Objects.equals(last.unit(), fragment.unit())) {
				merged.set(merged.size() - 1, new Fragment(last.unit(), last.page(), last.text() + "\n\n" + fragment.text()));
			}
			else {
				merged.add(fragment);
			}
		}
		return merged;
	}

	private static String capitalized(String text) {
		String lower = text.toLowerCase();
		return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
	}

}
