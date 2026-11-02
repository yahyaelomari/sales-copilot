package com.yahyaelomari.presales.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MappingTableTest {

	private static MappingTable table;

	@BeforeAll
	static void load() throws IOException {
		table = new MappingTable();
	}

	@Test
	void everyRowIsCompleteAndWellFormed() {
		assertThat(table.rows().size()).isGreaterThanOrEqualTo(25);
		assertThat(table.rows()).extracting(FindingMapping::id).doesNotHaveDuplicates();
		assertThat(table.rows()).allSatisfy(row -> {
			assertThat(row.masvs()).matches("MASVS-[A-Z]+-\\d");
			assertThat(row.cwe()).matches("CWE-\\d+");
			assertThat(row.top10()).isNotEmpty();
			assertThat(row.severity()).isIn("High", "Medium", "Low");
			assertThat(row.businessImpact()).isNotBlank();
			assertThat(row.fix()).isNotBlank();
		});
	}

	@Test
	void theWordingHasNoDashesForHandingIn() {
		assertThat(table.rows()).allSatisfy(row -> assertThat(row.businessImpact() + row.fix() + row.finding()).doesNotContain("—", "–"));
	}

	@Test
	void findsARowByItsIdNameOrScannerAlias() {
		assertThat(table.lookup("cleartext-storage")).get().extracting(FindingMapping::cwe).isEqualTo("CWE-312");
		assertThat(table.lookup("Sensitive data stored in cleartext on the device")).get().extracting(FindingMapping::id).isEqualTo("cleartext-storage");
		assertThat(table.lookup("INSECURE_TLS_VALIDATION")).get().extracting(FindingMapping::id).isEqualTo("tls-validation");
		assertThat(table.lookup("The app has allowBackup set to true")).get().extracting(FindingMapping::id).isEqualTo("backup-exposure");
	}

	@Test
	void aFindingWithNoRowIsNotGuessed() {
		assertThat(table.lookup("Quantum entanglement in the sprockets")).isEmpty();
		assertThat(table.lookup("")).isEmpty();
	}

	@Test
	void aLongerMoreSpecificNameWins() {
		assertThat(table.lookup("hardcoded encryption key found in resources")).get().extracting(FindingMapping::id).isEqualTo("hardcoded-key");
	}

	@Test
	void noRowClaimsMoreThanTheStandardSays() {
		// Pinning and obfuscation are defence in depth: PCI DSS has no such requirement.
		assertThat(table.lookup("no-pinning")).get().extracting(FindingMapping::pciDss).asList().isEmpty();
		assertThat(table.lookup("no-obfuscation")).get().extracting(FindingMapping::pciDss).asList().isEmpty();
	}

}
