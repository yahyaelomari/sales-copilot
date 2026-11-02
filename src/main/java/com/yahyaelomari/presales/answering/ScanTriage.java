package com.yahyaelomari.presales.answering;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.mapping.FindingMapping;
import com.yahyaelomari.presales.mapping.MappingTable;

/**
 * Sorts a whole scan report through the table, with no model call: which findings map to the
 * chain, how many times each appears, and which have no row. Unmapped findings stay visible.
 */
@Component
public class ScanTriage {

	public record ScanFinding(String title, String severity) {
	}

	public record MappedGroup(FindingMapping mapping, String worstSeverity, List<String> titles) {
	}

	public record Triage(int total, int mapped, List<MappedGroup> groups, List<ScanFinding> unmapped) {
	}

	private final MappingTable table;

	public ScanTriage(MappingTable table) {
		this.table = table;
	}

	public Triage triage(List<ScanFinding> findings) {
		Map<String, List<ScanFinding>> byRow = new LinkedHashMap<>();
		Map<String, FindingMapping> rows = new LinkedHashMap<>();
		List<ScanFinding> unmapped = new ArrayList<>();
		for (ScanFinding finding : findings) {
			this.table.lookup(finding.title()).ifPresentOrElse(row -> {
				rows.put(row.id(), row);
				byRow.computeIfAbsent(row.id(), id -> new ArrayList<>()).add(finding);
			}, () -> unmapped.add(finding));
		}
		List<MappedGroup> groups = new ArrayList<>();
		for (Map.Entry<String, List<ScanFinding>> entry : byRow.entrySet()) {
			List<ScanFinding> items = entry.getValue();
			String worst = items.stream().map(ScanFinding::severity).max((a, b) -> rank(a) - rank(b)).orElse(null);
			groups.add(new MappedGroup(rows.get(entry.getKey()), worst, items.stream().map(ScanFinding::title).toList()));
		}
		groups.sort((a, b) -> rank(b.worstSeverity()) - rank(a.worstSeverity()));
		int mapped = findings.size() - unmapped.size();
		return new Triage(findings.size(), mapped, groups, unmapped);
	}

	private static int rank(String severity) {
		return switch (String.valueOf(severity).toLowerCase(Locale.ROOT)) {
			case "critical" -> 4;
			case "high" -> 3;
			case "medium", "warning" -> 2;
			case "low" -> 1;
			default -> 0;
		};
	}

}
