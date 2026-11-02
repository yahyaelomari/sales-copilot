package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CweIngesterTest {

	@TempDir
	Path dir;

	@Test
	void readsOnlyTheWantedEntriesWithStatusAndDescription() throws Exception {
		Path file = this.dir.resolve("cwec.xml");
		Files.writeString(file, """
				<Weakness_Catalog xmlns="http://cwe.mitre.org/cwe-8"><Weaknesses>
				<Weakness ID="312" Name="Cleartext Storage" Status="Draft"><Description>Stores sensitive data in cleartext.</Description>
				<Extended_Description>Attackers read it.</Extended_Description></Weakness>
				<Weakness ID="613" Name="DEPRECATED: Old" Status="Deprecated"><Description>Gone.</Description></Weakness>
				<Weakness ID="999" Name="Other" Status="Draft"><Description>Not wanted.</Description></Weakness>
				</Weaknesses></Weakness_Catalog>
				""");

		Map<String, CweIngester.Weakness> found = CweIngester.read(file, Set.of("312", "613"));

		assertThat(found).containsOnlyKeys("312", "613");
		assertThat(found.get("312").name()).isEqualTo("Cleartext Storage");
		assertThat(found.get("312").description()).contains("Stores sensitive data", "Attackers read it");
		assertThat(found.get("613").status()).isEqualTo("Deprecated");
	}

	@Test
	void anExternalEntityIsNotFollowed() throws Exception {
		Path secret = this.dir.resolve("secret.txt");
		Files.writeString(secret, "TOP_SECRET");
		Path file = this.dir.resolve("cwec.xml");
		Files.writeString(file, "<!DOCTYPE c [<!ENTITY x SYSTEM \"" + secret.toUri() + "\">]><c><Weakness ID=\"1\" Name=\"n\" Status=\"Draft\"><Description>&x;</Description></Weakness></c>");

		try {
			assertThat(CweIngester.read(file, Set.of("1")).toString()).doesNotContain("TOP_SECRET");
		}
		catch (java.io.IOException ex) {
			// Refusing the file outright is fine too.
			assertThat(ex.getMessage()).doesNotContain("TOP_SECRET");
		}
	}

}
