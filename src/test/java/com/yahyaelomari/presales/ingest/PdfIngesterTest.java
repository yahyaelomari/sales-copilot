package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.yahyaelomari.presales.ingest.PdfSources.PdfSource;
import com.yahyaelomari.presales.ingest.PdfSources.Splitter;

/** Real PDF files, generated here, through the real model and Postgres. */
@SpringBootTest
@ActiveProfiles("test")
class PdfIngesterTest {

	@TempDir
	Path dir;

	@Autowired
	PdfIngester ingester;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void empty() {
		this.jdbc.execute("TRUNCATE vector_store");
	}

	@Test
	void citesTheArticleAndTheRealPage() throws Exception {
		Path pdf = pdf("law.pdf", List.of("Preamble text that is long enough to be kept here for sure.",
				"Article 23\nThe controller must protect personal data against loss and unauthorized access."));

		this.ingester.ingest(List.of(source(pdf, Splitter.ARTICLE)));

		Map<String, Object> row = this.jdbc.queryForMap("SELECT content, metadata->>'section' s, (metadata->>'page')::int p, "
				+ "metadata->>'lang' l, metadata->>'collection' c FROM vector_store WHERE metadata->>'section' = 'Article 23'");
		assertThat(row.get("p")).isEqualTo(2);
		assertThat(row.get("l")).isEqualTo("fr");
		assertThat(row.get("c")).isEqualTo("compliance");
		assertThat((String) row.get("content")).startsWith("Test law | Article 23\n").contains("protect personal data");
	}

	@Test
	void runningTwiceIsFree() throws Exception {
		Path pdf = pdf("law.pdf", List.of("Article 1\nA rule that is long enough to be kept in the knowledge base."));

		PdfIngester.Report first = this.ingester.ingest(List.of(source(pdf, Splitter.ARTICLE)));
		int rows = this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class);
		PdfIngester.Report second = this.ingester.ingest(List.of(source(pdf, Splitter.ARTICLE)));

		assertThat(first.unchanged()).isZero();
		assertThat(second.unchanged()).isEqualTo(1);
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class)).isEqualTo(rows).isPositive();
	}

	@Test
	void aMissingFileIsReportedNotFatal() throws Exception {
		PdfIngester.Report report = this.ingester.ingest(List.of(source(this.dir.resolve("nope.pdf"), Splitter.PAGES)));

		assertThat(report.missing()).isEqualTo(1);
	}

	@Test
	void pagesModeKeepsEachPageNumber() throws Exception {
		Path pdf = pdf("book.pdf", List.of("First page with enough words to be stored in the knowledge base.",
				"Second page with enough words to be stored in the knowledge base."));

		this.ingester.ingest(List.of(source(pdf, Splitter.PAGES)));

		assertThat(this.jdbc.queryForList("SELECT (metadata->>'page')::int FROM vector_store ORDER BY 1", Integer.class))
			.containsExactly(1, 2);
	}

	@Test
	void theCatalogueLoadsAndAPrivateOneIsOptional() throws Exception {
		assertThat(PdfSources.load(this.dir.resolve("absent.yaml"))).extracting(PdfSource::id)
			.contains("pci-dss", "law-09-08", "law-05-20", "dnssi");
	}

	@Test
	void aBrokenFileIsCountedAndTheOthersStillLoad() throws Exception {
		Path broken = this.dir.resolve("broken.pdf");
		java.nio.file.Files.writeString(broken, "this is not a pdf");
		Path good = pdf("good.pdf", List.of("A page with enough words to be kept in the knowledge base for sure."));

		PdfIngester.Report report = this.ingester.ingest(List.of(source(broken, Splitter.PAGES),
				new PdfSource("good", good, "playbook", "Good", "Good", null, Splitter.PAGES, null, null)));

		assertThat(report.failed()).isEqualTo(1);
		assertThat(report.sources()).isEqualTo(1);
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class)).isPositive();
	}

	@Autowired
	ChunkStore store;

	@Test
	void aNulCharacterIsRemovedNotFatal() {
		this.store.replace("nul", List.of(new ChunkStore.Chunk("Some\u0000 text.", Map.of("collection", "playbook"))));

		assertThat(this.jdbc.queryForObject("SELECT content FROM vector_store", String.class)).isEqualTo("Some text.");
	}

	@Test
	void aPrivateCatalogueAddsBooksWithTheirRealTitles() throws Exception {
		Path catalogue = this.dir.resolve("books.yaml");
		java.nio.file.Files.writeString(catalogue, """
				sources:
				  - id: my-book
				    file: library/some-site-name-copy.pdf
				    collection: playbook
				    source: My Book (Author Name)
				    title: My Book
				    splitter: PAGES
				""");

		PdfSource book = PdfSources.load(catalogue).getLast();

		assertThat(book.source()).isEqualTo("My Book (Author Name)");
		assertThat(book.collection()).isEqualTo("playbook");
		assertThat(book.url()).isNull();
	}

	private PdfSource source(Path file, Splitter splitter) {
		return new PdfSource("test", file, "compliance", "Test law", "A test law", "https://example.org/law", splitter, "fr", null);
	}

	private Path pdf(String name, List<String> pages) throws Exception {
		Path file = this.dir.resolve(name);
		try (PDDocument document = new PDDocument()) {
			for (String text : pages) {
				PDPage page = new PDPage();
				document.addPage(page);
				try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
					stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
					stream.setLeading(14);
					stream.beginText();
					stream.newLineAtOffset(50, 700);
					for (String line : text.split("\n")) {
						stream.showText(line);
						stream.newLine();
					}
					stream.endText();
				}
			}
			document.save(file.toFile());
		}
		return file;
	}

}
