package com.yahyaelomari.presales.answering;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

class CitationCheckerTest {

	private static final Set<String> SENT = Set.of("S1", "S2");

	@Test
	void everySentenceCitedIsVerified() {
		var result = CitationChecker.check("Apps store data securely [S1]. Keys live in the keystore [S2].", SENT);

		assertThat(result.verified()).isTrue();
		assertThat(result.cited()).containsExactly("S1", "S2");
	}

	@Test
	void aCitationThatWasNeverSentIsCaught() {
		var result = CitationChecker.check("Apps store data securely [S9].", SENT);

		assertThat(result.verified()).isFalse();
		assertThat(result.unknown()).containsExactly("S9");
		assertThat(result.cited()).isEmpty();
	}

	@Test
	void oneFakeCitationAmongRealOnesStillFails() {
		var result = CitationChecker.check("Apps store data securely [S1][S7].", SENT);

		assertThat(result.verified()).isFalse();
		assertThat(result.unknown()).containsExactly("S7");
	}

	@Test
	void noCitationAtAllFails() {
		var result = CitationChecker.check("Apps store data securely.", SENT);

		assertThat(result.verified()).isFalse();
		assertThat(result.uncitedSentences()).containsExactly("Apps store data securely.");
	}

	@Test
	void oneUncitedClaimAmongCitedOnesIsNamed() {
		var result = CitationChecker.check("Apps store data securely [S1]. Ostorlab is the best scanner.", SENT);

		assertThat(result.verified()).isFalse();
		assertThat(result.uncitedSentences()).containsExactly("Ostorlab is the best scanner.");
	}

	@Test
	void acceptsTheCitationAfterThePeriodAndCommaLists() {
		assertThat(CitationChecker.check("Apps store data. [S1] Keys are protected. [S2]", SENT).verified()).isTrue();
		assertThat(CitationChecker.check("Apps store data [S1, S2].", SENT).verified()).isTrue();
	}

	@Test
	void versionsAndAbbreviationsDoNotBreakSentences() {
		assertThat(CitationChecker.check("PCI DSS v4.0.1 applies to e.g. card data [S1].", SENT).verified()).isTrue();
	}

	@Test
	void aListIntroductionNeedsNoCitation() {
		assertThat(CitationChecker.check("Two points:\n- Encrypt data [S1].\n- Use the keystore [S2].", SENT).verified())
			.isTrue();
	}

	@Test
	void sayingTheSourcesAreSilentNeedsNoCitation() {
		assertThat(CitationChecker.check("Store it securely [S1]. The sources don't say how often to rotate keys.", SENT).verified()).isTrue();
		assertThat(CitationChecker.check("Stockez-la [S1]. Les extraits ne précisent pas la durée.", SENT).verified()).isTrue();
	}

	@Test
	void aClaimAboutTheSourcesWithoutSilenceStillNeedsACitation() {
		assertThat(CitationChecker.check("Stored securely [S1]. The sources say Ostorlab wins.", SENT).verified()).isFalse();
	}

	@Test
	void silenceAloneIsNotAVerifiedAnswer() {
		assertThat(CitationChecker.check("The sources do not say.", SENT).verified()).isFalse();
	}

	@Test
	void aSectionTitleNeedsNoCitationButAShoutedClaimDoes() {
		assertThat(CitationChecker.check("PAIN\nWhat hurts today? [S1]\nCOMPETITION AND CURRENT TOOLS\nWhat do you use now? [S2]", SENT).verified()).isTrue();
		assertThat(CitationChecker.check("Stored securely [S1].\nOSTORLAB IS THE BEST SCANNER IN THE WHOLE WORLD BY FAR.", SENT).verified()).isFalse();
	}

	@Test
	void aListNumberIsNotAClaim() {
		assertThat(CitationChecker.check("1. What hurts today? [S1]\n2. What do you use now? [S2]", SENT).verified()).isTrue();
	}

	@Test
	void aNormalBracketIsNotACitation() {
		assertThat(CitationChecker.check("See the list [1].", SENT).cited()).isEmpty();
	}

}
