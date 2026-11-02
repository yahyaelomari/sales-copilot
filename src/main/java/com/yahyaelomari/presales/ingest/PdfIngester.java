package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.ingest.PdfFragments.Fragment;
import com.yahyaelomari.presales.ingest.PdfSources.PdfSource;

/**
 * Loads PDFs page by page, keeping the page number for citations. It reads with PDFBox in
 * content order: Spring AI's page reader keeps the visual layout, which interleaves the
 * columns of the PCI DSS tables line by line.
 */
@Component
public class PdfIngester {

	private static final Logger log = LoggerFactory.getLogger(PdfIngester.class);

	private static final int OVERLAP_TOKENS = 30;

	private static final int MIN_PAGE_CHARS = 40;

	private static final int MIN_CHARS_PER_PAGE = 100;

	public record Report(int sources, int missing, int failed, int unchanged, int chunks) {
	}

	private final Chunker chunker;

	private final ChunkStore store;

	public PdfIngester(Chunker chunker, ChunkStore store) {
		this.chunker = chunker;
		this.store = store;
	}

	Report ingest(List<PdfSource> sources) throws IOException {
		int done = 0, missing = 0, failed = 0, unchanged = 0, chunks = 0;
		for (PdfSource source : sources) {
			if (!Files.exists(source.file())) {
				log.warn("Missing {}, skipped", source.file());
				missing++;
				continue;
			}
			try {
				List<ChunkStore.Chunk> sourceChunks = chunksOf(source);
				ChunkStore.Outcome outcome = this.store.replace("pdf/" + source.id(), sourceChunks);
				done++;
				chunks += sourceChunks.size();
				if (outcome == ChunkStore.Outcome.UNCHANGED) {
					unchanged++;
				}
				log.info("{}: {} chunks, {}", source.id(), sourceChunks.size(), outcome);
			}
			catch (IOException | RuntimeException ex) {
				// One bad file must not stop the others. Its old chunks stay until a run succeeds.
				failed++;
				log.error("{} failed: {}", source.id(), ex.toString());
			}
		}
		return new Report(done, missing, failed, unchanged, chunks);
	}

	private List<ChunkStore.Chunk> chunksOf(PdfSource source) throws IOException {
		List<String> pages;
		TreeMap<Integer, String> chapters;
		try (PDDocument document = Loader.loadPDF(source.file().toFile())) {
			pages = readPages(document);
			chapters = chapters(document);
		}
		int chars = pages.stream().mapToInt(String::length).sum();
		if (chars / Math.max(1, pages.size()) < MIN_CHARS_PER_PAGE) {
			log.warn("{} has almost no text: it may be a scan and need OCR", source.id());
		}
		List<String> cleaned = PdfTextCleaner.removeRepeatedLines(pages);

		List<Fragment> fragments = switch (source.splitter()) {
			case ARTICLE -> PdfFragments.articles(cleaned, 1);
			case PCI -> PdfFragments.requirements(cleaned, 1);
			case PAGES -> byPage(cleaned);
		};

		String date = LocalDate.ofInstant(Files.getLastModifiedTime(source.file()).toInstant(), java.time.ZoneId.systemDefault()).toString();
		List<ChunkStore.Chunk> chunks = new ArrayList<>();
		for (Fragment fragment : fragments) {
			if (fragment.text().length() < MIN_PAGE_CHARS) {
				continue;
			}
			Map.Entry<Integer, String> chapter = chapters.floorEntry(fragment.page());
			String section = (fragment.unit() != null) ? fragment.unit() : (chapter != null) ? chapter.getValue() : null;
			String header = (section != null) ? source.source() + " | " + section : source.source();
			int overlap = (source.splitter() == PdfSources.Splitter.PAGES) ? OVERLAP_TOKENS : 0;
			for (String text : this.chunker.chunk(shortened(header), fragment.text(), overlap)) {
				chunks.add(new ChunkStore.Chunk(text, metadata(source, section, fragment.page(), date)));
			}
		}
		return chunks;
	}

	private static List<String> readPages(PDDocument document) throws IOException {
		List<String> pages = new ArrayList<>();
		PDFTextStripper stripper = new PDFTextStripper();
		for (int i = 1; i <= document.getNumberOfPages(); i++) {
			stripper.setStartPage(i);
			stripper.setEndPage(i);
			pages.add(stripper.getText(document));
		}
		return pages;
	}

	private static List<Fragment> byPage(List<String> pages) {
		List<Fragment> fragments = new ArrayList<>();
		for (int i = 0; i < pages.size(); i++) {
			String text = PdfTextCleaner.joinLines(pages.get(i));
			if (!text.isEmpty()) {
				fragments.add(new Fragment(null, i + 1, text));
			}
		}
		return fragments;
	}

	/** The bookmarks of the PDF, as first page to chapter title. */
	private static TreeMap<Integer, String> chapters(PDDocument document) throws IOException {
		TreeMap<Integer, String> chapters = new TreeMap<>();
		if (document.getDocumentCatalog().getDocumentOutline() != null) {
			collect(document, document.getDocumentCatalog().getDocumentOutline(), chapters);
		}
		return chapters;
	}

	private static void collect(PDDocument document, PDOutlineNode node, TreeMap<Integer, String> chapters) throws IOException {
		for (PDOutlineItem item : node.children()) {
			String title = item.getTitle();
			if (item.getDestination() instanceof PDPageDestination destination && title != null) {
				PDPage page = destination.getPage();
				int index = (page != null) ? document.getPages().indexOf(page) : destination.getPageNumber();
				if (index >= 0) {
					chapters.put(index + 1, title.replaceAll("\\s+", " ").strip());
				}
			}
			collect(document, item, chapters);
		}
	}

	private static String shortened(String header) {
		return (header.length() > 110) ? header.substring(0, 110) : header;
	}

	private static Map<String, Object> metadata(PdfSource source, String section, int page, String date) {
		Map<String, Object> metadata = new HashMap<>();
		metadata.put("collection", source.collection());
		metadata.put("source", source.source());
		metadata.put("title", source.title());
		metadata.put("page", page);
		metadata.put("date", date);
		if (section != null) {
			metadata.put("section", section);
		}
		if (source.url() != null) {
			metadata.put("url", source.url());
		}
		if (source.lang() != null) {
			metadata.put("lang", source.lang());
		}
		if (source.licence() != null) {
			metadata.put("licence", source.licence());
		}
		return metadata;
	}

}
