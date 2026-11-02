package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Small files shaped like the real repositories, through the real model and Postgres. */
@SpringBootTest
@ActiveProfiles("test")
class OwaspIngesterTest {

	private static final String CONTROL = """
			# MASVS-STORAGE-1

			## Control

			The app securely stores sensitive data.

			## Description

			Apps handle sensitive data from many sources and usually need to store it locally.
			""";

	@TempDir
	Path root;

	@Autowired
	OwaspIngester ingester;

	@Autowired
	EmbeddingModel embeddingModel;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void empty() throws IOException {
		this.jdbc.execute("TRUNCATE vector_store");
		write("masvs/controls/MASVS-STORAGE-1.md", CONTROL);
		Files.writeString(this.root.resolve("FETCHED_ON"), "2026-11-02\n");
	}

	@Test
	void keepsTheCitationMetadataOnEveryChunk() throws Exception {
		this.ingester.ingest(this.root);

		Map<String, Object> row = this.jdbc.queryForMap(
				"SELECT content, metadata->>'collection' c, metadata->>'source' s, metadata->>'item_id' i, metadata->>'url' u, "
						+ "metadata->>'date' d, metadata->>'licence' l FROM vector_store");
		assertThat(row.get("c")).isEqualTo("domain");
		assertThat(row.get("s")).isEqualTo("OWASP MASVS");
		assertThat(row.get("i")).isEqualTo("MASVS-STORAGE-1");
		assertThat(row.get("u")).isEqualTo("https://github.com/OWASP/masvs/blob/master/controls/MASVS-STORAGE-1.md");
		assertThat(row.get("d")).isEqualTo("2026-11-02");
		assertThat((String) row.get("l")).contains("CC BY-SA");
		// One control, one chunk: the statement and its description together, so queryForMap found a single row.
		assertThat((String) row.get("content")).startsWith("MASVS-STORAGE-1")
			.contains("securely stores sensitive data")
			.contains("usually need to store it locally");
	}

	@Test
	void runningTwiceCreatesNoDuplicatesAndDoesNoWork() throws Exception {
		OwaspIngester.Report first = this.ingester.ingest(this.root);
		int rows = count();

		OwaspIngester.Report second = this.ingester.ingest(this.root);

		assertThat(count()).isEqualTo(rows).isPositive();
		assertThat(first.unchanged()).isZero();
		assertThat(second.unchanged()).isEqualTo(second.files());
	}

	@Test
	void aChangedFileReplacesOnlyItsOwnChunks() throws Exception {
		write("masvs/controls/MASVS-AUTH-1.md", "# MASVS-AUTH-1\n\n## Control\n\nThe app uses secure authentication.\n");
		this.ingester.ingest(this.root);

		write("masvs/controls/MASVS-STORAGE-1.md", "# MASVS-STORAGE-1\n\n## Control\n\nA new wording of the control.\n");
		this.ingester.ingest(this.root);

		List<String> contents = this.jdbc.queryForList("SELECT content FROM vector_store", String.class);
		assertThat(contents).anyMatch(c -> c.contains("new wording"));
		assertThat(contents).noneMatch(c -> c.contains("securely stores"));
		assertThat(contents).anyMatch(c -> c.contains("secure authentication"));
	}

	@Test
	void skipsDeprecatedAndPlaceholderTests() throws Exception {
		write("mastg/tests/android/MASTG-TEST-0001.md",
				"---\ntitle: Old test\nstatus: deprecated\n---\n\n## Overview\n\nDEPRECATED_MARKER text.\n");
		write("mastg/tests-beta/android/MASTG-TEST-0300.md",
				"---\ntitle: Empty test\nstatus: placeholder\n---\n\n## Overview\n\nPLACEHOLDER_MARKER text.\n");

		OwaspIngester.Report report = this.ingester.ingest(this.root);

		assertThat(report.skipped()).isEqualTo(2);
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store WHERE content LIKE '%_MARKER%'", Integer.class))
			.isZero();
	}

	@Test
	void usesTheIdAndTitleFromFrontMatterAndDropsCode() throws Exception {
		write("mastg/tests-beta/android/MASTG-TEST-0200.md", """
				---
				title: Files Written to External Storage
				id: MASTG-TEST-0200
				---

				## Overview

				The goal is to inspect files on external storage.

				```java
				SECRET_CODE_MARKER();
				```
				""");

		this.ingester.ingest(this.root);

		String content = this.jdbc.queryForObject(
				"SELECT content FROM vector_store WHERE metadata->>'item_id' = 'MASTG-TEST-0200' LIMIT 1", String.class);
		assertThat(content).startsWith("MASTG-TEST-0200: Files Written to External Storage | Overview");
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store WHERE content LIKE '%SECRET_CODE_MARKER%'",
				Integer.class)).isZero();
	}

	@Test
	void keepsOnlyTheRisksOfTheApiTopTen() throws Exception {
		write("API-Security/editions/2023/en/0x00-notice.md", "# Notice\n\nLICENCE_NOTICE_MARKER.\n");
		write("API-Security/editions/2023/en/0xa1-bola.md", "# API1:2023 BOLA\n\n## Is the API Vulnerable?\n\nCheck object IDs.\n");

		this.ingester.ingest(this.root);

		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM vector_store WHERE content LIKE '%LICENCE_NOTICE%'", Integer.class))
			.isZero();
		assertThat(this.jdbc.queryForObject(
				"SELECT count(*) FROM vector_store WHERE metadata->>'source' = 'OWASP API Security Top 10 2023'", Integer.class))
			.isPositive();
	}

	@Test
	void theLastWordOfAFullChunkStillChangesItsVector() {
		String prefix = "security ".repeat(Chunker.MAX_TOKENS - 2);

		assertThat(this.embeddingModel.embed(prefix + "cat")).isNotEqualTo(this.embeddingModel.embed(prefix + "bank"));
	}

	private int count() {
		return this.jdbc.queryForObject("SELECT count(*) FROM vector_store", Integer.class);
	}

	private void write(String relative, String text) throws IOException {
		Path file = this.root.resolve(relative);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

}
