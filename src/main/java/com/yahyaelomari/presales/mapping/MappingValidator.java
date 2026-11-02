package com.yahyaelomari.presales.mapping;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Fails if the table cites anything that does not exist in the real corpus: no invented references. */
@Component
public class MappingValidator {

	private final MappingTable table;

	private final JdbcTemplate jdbc;

	public MappingValidator(MappingTable table, JdbcTemplate jdbc) {
		this.table = table;
		this.jdbc = jdbc;
	}

	public List<String> problems() {
		List<String> problems = new ArrayList<>();
		for (FindingMapping row : this.table.rows()) {
			require(problems, row, "MASVS", row.masvs(), "metadata->>'source' = 'OWASP MASVS' AND metadata->>'item_id' = ?", row.masvs());
			require(problems, row, "CWE", row.cwe(), "metadata->>'source' = 'MITRE CWE' AND metadata->>'item_id' = ?", row.cwe());
			if (exists("metadata->>'source' = 'MITRE CWE' AND metadata->>'item_id' = ? AND metadata->>'status' = 'Deprecated'", row.cwe())) {
				problems.add(row.id() + ": " + row.cwe() + " is deprecated in the CWE catalogue");
			}
			for (String top : row.top10()) {
				String pattern = top.startsWith("API") ? top + "%" : top + ":%";
				require(problems, row, "Top 10", top, "metadata->>'title' LIKE ('%' || ?)", pattern);
			}
			for (String requirement : row.pciDss()) {
				require(problems, row, "PCI DSS", requirement, "metadata->>'source' = 'PCI DSS v4.0.1' AND metadata->>'section' = ?", "Requirement " + requirement);
			}
			if (row.law0908() != null) {
				require(problems, row, "Law 09-08", row.law0908(), "metadata->>'source' = 'Moroccan law 09-08' AND metadata->>'section' = ?", row.law0908());
			}
			if (row.gdpr() != null) {
				require(problems, row, "GDPR", row.gdpr(), "metadata->>'url' LIKE ?", "%/art-" + row.gdpr() + "-gdpr/");
			}
		}
		return problems;
	}

	private void require(List<String> problems, FindingMapping row, String kind, String reference, String where, String value) {
		if (!exists(where, value)) {
			problems.add(row.id() + ": " + kind + " " + reference + " is not in the corpus");
		}
	}

	private boolean exists(String where, String value) {
		return Boolean.TRUE.equals(this.jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM vector_store WHERE " + where + ")", Boolean.class, value));
	}

}
