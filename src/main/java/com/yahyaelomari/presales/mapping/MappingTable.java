package com.yahyaelomari.presales.mapping;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The chain from a finding to a regulation, as a table a person reviewed. These links are facts:
 * they stay the same every time and can be tested, so neither search nor the model decides them.
 */
@Component
public class MappingTable {

	private static final int COLUMNS = 12;

	private final List<FindingMapping> rows;

	public MappingTable() throws IOException {
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(
				new ClassPathResource("mapping/findings.csv").getInputStream(), StandardCharsets.UTF_8))) {
			this.rows = reader.lines().skip(1).filter(line -> !line.isBlank()).map(MappingTable::parse).toList();
		}
	}

	public List<FindingMapping> rows() {
		return this.rows;
	}

	/**
	 * Finds the row for a finding by its id or a known name, the longest match first. Nothing
	 * close enough means empty: a finding with no row is reported as unmapped, never guessed.
	 */
	public Optional<FindingMapping> lookup(String finding) {
		String text = normalized(finding);
		Optional<FindingMapping> exact = this.rows.stream().filter(r -> r.id().equals(text.replace(' ', '-'))).findFirst();
		if (exact.isPresent()) {
			return exact;
		}
		record Hit(FindingMapping row, int length) {
		}
		List<Hit> hits = new ArrayList<>();
		for (FindingMapping row : this.rows) {
			List<String> names = new ArrayList<>(row.aliases());
			names.add(row.finding());
			for (String name : names) {
				String alias = normalized(name);
				if (!alias.isEmpty() && (" " + text + " ").contains(" " + alias + " ")) {
					hits.add(new Hit(row, alias.length()));
				}
			}
		}
		return hits.stream().max(Comparator.comparingInt(Hit::length)).map(Hit::row);
	}

	private static String normalized(String text) {
		return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}.]+", " ").strip();
	}

	private static FindingMapping parse(String line) {
		List<String> c = fields(line);
		if (c.size() != COLUMNS) {
			throw new IllegalStateException("Expected " + COLUMNS + " columns, got " + c.size() + ": " + line);
		}
		return new FindingMapping(c.get(0), c.get(1), split(c.get(2), "\\|"), c.get(3), c.get(4), split(c.get(5), ";"),
				split(c.get(6), ";"), blankToNull(c.get(7)), blankToNull(c.get(8)), c.get(9), c.get(10), c.get(11));
	}

	/** Every field is quoted and none holds a quote, which keeps the file readable in any editor. */
	private static List<String> fields(String line) {
		String trimmed = line.strip();
		return Arrays.asList(trimmed.substring(1, trimmed.length() - 1).split("\",\"", -1));
	}

	private static List<String> split(String value, String separator) {
		return value.isEmpty() ? List.of() : List.of(value.split(separator));
	}

	private static String blankToNull(String value) {
		return value.isEmpty() ? null : value;
	}

}
