package com.yahyaelomari.presales.ingest;

import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Runs one ingestion from the command line, then the app exits: scripts/ingest.sh owasp */
@Component
@ConditionalOnProperty("ingest")
class IngestRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(IngestRunner.class);

	private final OwaspIngester owasp;

	IngestRunner(OwaspIngester owasp) {
		this.owasp = owasp;
	}

	@Override
	public void run(ApplicationArguments args) throws Exception {
		String what = args.getOptionValues("ingest").getFirst();
		switch (what) {
			case "owasp" -> log.info("OWASP: {}", this.owasp.ingest(Path.of("library/sources/owasp")));
			default -> throw new IllegalArgumentException("Unknown ingestion: " + what);
		}
	}

}
