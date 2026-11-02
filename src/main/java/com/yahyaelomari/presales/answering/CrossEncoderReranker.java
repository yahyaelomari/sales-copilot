package com.yahyaelomari.presales.answering;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * A second, slower model that reads the question and a passage together and scores the pair.
 * Embeddings compare two summaries made apart, so this is more accurate, and too slow for the
 * whole corpus. It runs on the few dozen candidates that search already found.
 */
@Component
public class CrossEncoderReranker {

	private static final Map<String, String> TOKENIZER_OPTIONS = Map.of("maxLength", "512", "truncation", "true", "padding", "false");

	private final RetrievalProperties properties;

	private volatile OrtSession session;

	private volatile HuggingFaceTokenizer tokenizer;

	private final OrtEnvironment environment = OrtEnvironment.getEnvironment();

	public CrossEncoderReranker(RetrievalProperties properties) {
		this.properties = properties;
	}

	/** Scores of each passage for the question, in the same order. Higher is more relevant. */
	public List<Double> scores(String question, List<String> passages) {
		try {
			load();
			List<Double> scores = new ArrayList<>();
			for (String passage : passages) {
				scores.add(score(question, passage));
			}
			return scores;
		}
		catch (IOException | OrtException ex) {
			throw new IllegalStateException("The reranker failed", ex);
		}
	}

	private double score(String question, String passage) throws OrtException {
		Encoding encoding = this.tokenizer.encode(question, passage);
		long[] ids = encoding.getIds();
		Map<String, OnnxTensor> inputs = new HashMap<>();
		try {
			for (String name : this.session.getInputNames()) {
				long[] values = switch (name) {
					case "input_ids" -> ids;
					case "attention_mask" -> encoding.getAttentionMask();
					case "token_type_ids" -> encoding.getTypeIds();
					default -> throw new IllegalStateException("Unexpected model input: " + name);
				};
				inputs.put(name, OnnxTensor.createTensor(this.environment, new long[][] { values }));
			}
			try (OrtSession.Result result = this.session.run(inputs)) {
				return ((float[][]) result.get(0).getValue())[0][0];
			}
		}
		finally {
			inputs.values().forEach(OnnxTensor::close);
		}
	}

	private synchronized void load() throws IOException, OrtException {
		if (this.session != null) {
			return;
		}
		Path dir = Path.of(System.getProperty("user.home"), ".cache", "presales-copilot", "onnx", this.properties.rerankModel().replace('/', '_'));
		Files.createDirectories(dir);
		String base = "https://huggingface.co/" + this.properties.rerankModel() + "/resolve/main/";
		Path model = download(base + "onnx/model.onnx", dir.resolve("model.onnx"));
		Path tokens = download(base + "tokenizer.json", dir.resolve("tokenizer.json"));
		try (InputStream in = Files.newInputStream(tokens)) {
			this.tokenizer = HuggingFaceTokenizer.newInstance(in, TOKENIZER_OPTIONS);
		}
		this.session = this.environment.createSession(model.toString());
	}

	private static Path download(String url, Path target) throws IOException {
		if (!Files.exists(target)) {
			Path partial = target.resolveSibling(target.getFileName() + ".part");
			try (InputStream in = URI.create(url).toURL().openStream()) {
				Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
			}
			Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
		}
		return target;
	}

	/** Package visible for tests: reorders ids by the scores of their passages. */
	static List<String> ordered(List<String> ids, List<Double> scores) {
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			order.add(i);
		}
		order.sort(Comparator.comparingDouble((Integer i) -> scores.get(i)).reversed());
		return order.stream().map(ids::get).toList();
	}

}
