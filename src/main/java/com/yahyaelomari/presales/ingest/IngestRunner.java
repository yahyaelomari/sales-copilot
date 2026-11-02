package com.yahyaelomari.presales.ingest;

import java.nio.file.Path;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.mapping.MappingValidator;

/** Runs one job from the command line, then the app exits: scripts/ingest.sh owasp | fetch-web | web | pdf | cwe | check-mapping | notes */
@Component
@ConditionalOnProperty("ingest")
class IngestRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(IngestRunner.class);

	private static final Path WEB_ROOT = Path.of("library/sources/web");

	private final OwaspIngester owasp;

	private final WebFetcher webFetcher;

	private final WebIngester webIngester;

	private final PdfIngester pdf;

	private final CweIngester cwe;

	private final MappingValidator mapping;

	private final NotesIngester notes;

	IngestRunner(OwaspIngester owasp, WebFetcher webFetcher, WebIngester webIngester, PdfIngester pdf, CweIngester cwe,
			MappingValidator mapping, NotesIngester notes) {
		this.notes = notes;
		this.pdf = pdf;
		this.cwe = cwe;
		this.mapping = mapping;
		this.owasp = owasp;
		this.webFetcher = webFetcher;
		this.webIngester = webIngester;
	}

	@Override
	public void run(ApplicationArguments args) throws Exception {
		String what = args.getOptionValues("ingest").getFirst();
		switch (what) {
			case "owasp" -> log.info("OWASP: {}", this.owasp.ingest(Path.of("library/sources/owasp")));
			case "fetch-web" -> log.info("Fetched: {}", this.webFetcher.fetch(WebSources.load(), WEB_ROOT));
			case "web" -> log.info("Web: {}", this.webIngester.ingest(WebSources.load(), WEB_ROOT));
			case "pdf" -> log.info("PDF: {}", this.pdf.ingest(PdfSources.load(Path.of("library/books.yaml"))));
			case "cwe" -> log.info("CWE: {}", this.cwe.ingest(Path.of("library/sources/cwe")));
			case "notes" -> log.info("Notes: {} chunks", this.notes.ingest(Path.of("knowledge/customers")));
			case "check-mapping" -> {
				List<String> problems = this.mapping.problems();
				problems.forEach(problem -> log.error("Mapping: {}", problem));
				log.info("Mapping check: {} problems", problems.size());
				if (!problems.isEmpty()) {
					throw new IllegalStateException("The mapping table cites sources that are not in the corpus");
				}
			}
			default -> throw new IllegalArgumentException("Unknown ingestion: " + what);
		}
	}

}
