package com.yahyaelomari.presales.answering;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.yahyaelomari.presales.answering.ScanTriage.ScanFinding;
import com.yahyaelomari.presales.mapping.MappingTable;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ScanTriageTest {

	private final ScanTriage triage = new ScanTriage(new MappingTable());

	ScanTriageTest() throws IOException {
	}

	/** The real scanner output, committed as a sample. */
	@Test
	void sortsTheRealScanOfThePracticeApp() {
		JsonNode report = JsonMapper.builder().build().readTree(Path.of("samples/insecurebankv2-mobsf-findings.json").toFile());
		List<ScanFinding> findings = report.path("findings").valueStream()
			.map(f -> new ScanFinding(f.path("title").asString(), f.path("severity").asString()))
			.toList();

		ScanTriage.Triage result = this.triage.triage(findings);

		assertThat(result.total()).isEqualTo(16);
		assertThat(result.groups()).extracting(g -> g.mapping().id())
			.contains("debuggable-app", "backup-exposure", "exported-component", "outdated-platform", "hardcoded-credentials", "excessive-data-collection");
		assertThat(result.unmapped()).extracting(ScanFinding::title).anyMatch(t -> t.contains("StrandHogg")).anyMatch(t -> t.contains("Janus"));
		assertThat(result.mapped() + result.unmapped().size()).isEqualTo(16);
		assertThat(result.groups().getFirst().worstSeverity()).isEqualTo("High");
	}

	@Test
	void groupsRepeatsOfOneProblem() {
		ScanTriage.Triage result = this.triage.triage(List.of(new ScanFinding("Activity A [android:exported=true]", "Medium"),
				new ScanFinding("Service B [android:exported=true]", "High")));

		assertThat(result.groups()).hasSize(1);
		assertThat(result.groups().getFirst().titles()).hasSize(2);
		assertThat(result.groups().getFirst().worstSeverity()).isEqualTo("High");
	}

	@Test
	void anUnknownFindingStaysVisible() {
		ScanTriage.Triage result = this.triage.triage(List.of(new ScanFinding("Quantum sprocket", "High")));

		assertThat(result.groups()).isEmpty();
		assertThat(result.unmapped()).hasSize(1);
	}

}
