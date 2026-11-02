package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.yahyaelomari.presales.ingest.PdfFragments.Fragment;

class PdfFragmentsTest {

	@Test
	void splitsAtArticlesAndNamesThem() {
		List<Fragment> fragments = PdfFragments.articles(List.of("""
				Préambule du texte.
				Article premier
				Définitions de la loi.
				Article 2
				Le responsable doit protéger
				les données.
				"""), 1);

		assertThat(fragments).extracting(Fragment::unit).containsExactly(null, "Article premier", "Article 2");
		assertThat(fragments.get(2).text()).isEqualTo("Le responsable doit protéger les données.");
	}

	@Test
	void anArticleAcrossAPageBreakCitesBothPages() {
		List<Fragment> fragments = PdfFragments.articles(List.of("Article 5\nDébut du texte.", "Fin du texte.\nArticle 6\nSuite."), 10);

		assertThat(fragments).extracting(Fragment::unit, Fragment::page)
			.containsExactly(org.assertj.core.groups.Tuple.tuple("Article 5", 10),
					org.assertj.core.groups.Tuple.tuple("Article 5", 11), org.assertj.core.groups.Tuple.tuple("Article 6", 11));
	}

	@Test
	void aMentionInsideASentenceIsNotAnArticle() {
		List<Fragment> fragments = PdfFragments.articles(List.of("Article 1\nVoir article 23 de la loi."), 1);

		assertThat(fragments).hasSize(1);
		assertThat(fragments.getFirst().text()).contains("article 23");
	}

	@Test
	void groupsARequirementWithItsTestingProcedures() {
		List<Fragment> fragments = PdfFragments.requirements(List.of("""
				3.5.1 PAN is rendered unreadable anywhere it is stored.
				3.5.1.a Examine documentation about the system.
				3.5.1.b Examine data repositories.
				3.5.2 Next requirement here.
				"""), 80);

		assertThat(fragments).extracting(Fragment::unit).containsExactly("Requirement 3.5.1", "Requirement 3.5.2");
		assertThat(fragments.getFirst().text()).contains("rendered unreadable", "Examine data repositories");
		assertThat(fragments.getFirst().page()).isEqualTo(80);
	}

	@Test
	void aFootnoteQuotingAnotherTextDoesNotRelabelTheArticle() {
		List<Fragment> fragments = PdfFragments.articles(List.of("Article 12\nLe traitement est soumis.\nArticle 24\nFootnote from a decree.\nArticle 13\nLa suite."), 1);

		assertThat(fragments).extracting(Fragment::unit).containsExactly("Article 12", "Article 13");
		assertThat(fragments.getFirst().text()).contains("Footnote from a decree");
	}

	@Test
	void versionNumbersAreNotRequirements() {
		assertThat(PdfFragments.requirements(List.of("Applies to PCI DSS 4.0.1 in full.\n40.1.1 Not valid.\n"), 1))
			.extracting(Fragment::unit)
			.containsOnlyNulls();
	}

	@Test
	void removesWhatRepeatsOnEveryPageEvenWithAPageNumber() {
		List<String> pages = List.of("Standard v4 Page 1\nReal text one", "Standard v4 Page 2\nReal text two",
				"Standard v4 Page 3\nReal text three", "Standard v4 Page 4\nReal text four\n12");

		List<String> cleaned = PdfTextCleaner.removeRepeatedLines(pages);

		assertThat(cleaned).containsExactly("Real text one", "Real text two", "Real text three", "Real text four");
	}

	@Test
	void articleHeadingsAreNeverTakenForAFooter() {
		List<String> pages = new java.util.ArrayList<>();
		for (int i = 1; i <= 10; i++) {
			pages.add("Article " + i + "\nText of the article.");
		}

		assertThat(PdfTextCleaner.removeRepeatedLines(pages).get(2)).startsWith("Article 3");
	}

	@Test
	void numberedLinesInTheIntroductionAreNotRequirements() {
		List<Fragment> fragments = PdfFragments.requirements(List.of("3.3.2 of the introduction mentions this.",
				"Requirement 1: Install and Maintain Controls\n1.1.1 Processes are defined."), 1);

		assertThat(fragments.getFirst().unit()).isNull();
		assertThat(fragments.getFirst().text()).contains("introduction");
		assertThat(fragments).extracting(Fragment::unit).contains("Requirement 1", "Requirement 1.1.1");
	}

	@Test
	void anAppendixDoesNotInheritTheLastRequirement() {
		List<Fragment> fragments = PdfFragments.requirements(List.of("Requirement 1: X\n12.10.7 Last rule here.",
				"Appendix A1: Additional requirements\nProviders must protect.\n"), 1);

		assertThat(fragments.getLast().unit()).isEqualTo("Appendix A1");
		assertThat(fragments.getLast().text()).contains("Providers must protect");
	}

	@Test
	void joinsWrappedLinesAndHyphenatedWords() {
		assertThat(PdfTextCleaner.joinLines("Sensitive infor-\nmation is\nencrypted.")).isEqualTo("Sensitive information is encrypted.");
		assertThat(PdfTextCleaner.joinLines("Keep MASVS-\nSTORAGE-1")).isEqualTo("Keep MASVS- STORAGE-1");
	}

}
