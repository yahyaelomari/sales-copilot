package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.knowledge.KnowledgeCollection;
import com.yahyaelomari.presales.mapping.FindingMapping;
import com.yahyaelomari.presales.mapping.MappingTable;

/** Loads only the CWE entries the mapping table uses, from MITRE's catalogue. */
@Component
public class CweIngester {

	public record Report(int entries, int unchanged, List<String> missing) {
	}

	record Weakness(String name, String status, String description) {
	}

	private final Chunker chunker;

	private final ChunkStore store;

	private final MappingTable table;

	public CweIngester(Chunker chunker, ChunkStore store, MappingTable table) {
		this.chunker = chunker;
		this.store = store;
		this.table = table;
	}

	Report ingest(Path root) throws IOException {
		Set<String> wanted = this.table.rows().stream().map(FindingMapping::cwe).map(c -> c.substring(4)).collect(Collectors.toSet());
		Map<String, Weakness> found = read(root.resolve("cwec.xml"), wanted);
		String date = Files.exists(root.resolve("FETCHED_ON")) ? Files.readString(root.resolve("FETCHED_ON")).strip() : "unknown";
		int unchanged = 0;
		for (Map.Entry<String, Weakness> entry : found.entrySet()) {
			String id = "CWE-" + entry.getKey();
			Weakness weakness = entry.getValue();
			List<ChunkStore.Chunk> chunks = new ArrayList<>();
			for (String text : this.chunker.chunk(id + ": " + weakness.name(), weakness.description(), 0)) {
				Map<String, Object> metadata = new HashMap<>();
				metadata.put("collection", KnowledgeCollection.DOMAIN.key());
				metadata.put("source", "MITRE CWE");
				metadata.put("title", id + ": " + weakness.name());
				metadata.put("item_id", id);
				metadata.put("status", weakness.status());
				metadata.put("url", "https://cwe.mitre.org/data/definitions/" + entry.getKey() + ".html");
				metadata.put("date", date);
				chunks.add(new ChunkStore.Chunk(text, metadata));
			}
			if (this.store.replace("cwe/" + id, chunks) == ChunkStore.Outcome.UNCHANGED) {
				unchanged++;
			}
		}
		List<String> missing = wanted.stream().filter(w -> !found.containsKey(w)).map(w -> "CWE-" + w).sorted().toList();
		return new Report(found.size(), unchanged, missing);
	}

	/** A streaming read: the catalogue is about 20 MB and only a few entries are needed. */
	static Map<String, Weakness> read(Path file, Set<String> wanted) throws IOException {
		Map<String, Weakness> found = new LinkedHashMap<>();
		XMLInputFactory factory = XMLInputFactory.newFactory();
		// The catalogue is downloaded data: no external entities.
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
		try (InputStream in = Files.newInputStream(file)) {
			XMLStreamReader xml = factory.createXMLStreamReader(in);
			String id = null, name = null, status = null;
			StringBuilder text = null;
			String capturing = null;
			while (xml.hasNext()) {
				int event = xml.next();
				if (event == XMLStreamConstants.START_ELEMENT) {
					String tag = xml.getLocalName();
					if (tag.equals("Weakness") && wanted.contains(xml.getAttributeValue(null, "ID"))) {
						id = xml.getAttributeValue(null, "ID");
						name = xml.getAttributeValue(null, "Name");
						status = xml.getAttributeValue(null, "Status");
						text = new StringBuilder();
					}
					else if (id != null && (tag.equals("Description") || tag.equals("Extended_Description"))) {
						capturing = tag;
					}
				}
				else if (event == XMLStreamConstants.CHARACTERS && capturing != null) {
					text.append(xml.getText());
				}
				else if (event == XMLStreamConstants.END_ELEMENT) {
					String tag = xml.getLocalName();
					if (tag.equals(capturing)) {
						capturing = null;
						text.append("\n\n");
					}
					else if (tag.equals("Weakness") && id != null) {
						found.put(id, new Weakness(name, status, text.toString().replaceAll("[ \\t]+", " ").strip()));
						id = null;
					}
				}
			}
			xml.close();
		}
		catch (XMLStreamException ex) {
			throw new IOException("Cannot read " + file, ex);
		}
		return found;
	}

}
