package com.yahyaelomari.presales.ingest;

import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Runs one job from the command line, then the app exits: scripts/ingest.sh owasp | fetch-web | web | pdf */
@Component
@ConditionalOnProperty("ingest")
class IngestRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(IngestRunner.class);

	private static final Path WEB_ROOT = Path.of("library/sources/web");

	private final OwaspIngester owasp;

	private final WebFetcher webFetcher;

	private final WebIngester webIngester;

	private final PdfIngester pdf;

	IngestRunner(OwaspIngester owasp, WebFetcher webFetcher, WebIngester webIngester, PdfIngester pdf) {
		this.pdf = pdf;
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
			default -> throw new IllegalArgumentException("Unknown ingestion: " + what);
		}
	}

}
