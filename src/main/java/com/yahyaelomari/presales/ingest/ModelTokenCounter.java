package com.yahyaelomari.presales.ingest;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;

/** Counts tokens the way the embedding model does, because that count decides what it ignores. */
@Component
public class ModelTokenCounter {

	private final HuggingFaceTokenizer tokenizer;

	public ModelTokenCounter() throws IOException {
		try (InputStream config = new ClassPathResource("onnx/all-MiniLM-L6-v2/tokenizer.json").getInputStream()) {
			this.tokenizer = HuggingFaceTokenizer.newInstance(config,
					Map.of("truncation", "false", "padding", "false"));
		}
	}

	public int count(String text) {
		return this.tokenizer.encode(text, false, false).getIds().length;
	}

}
