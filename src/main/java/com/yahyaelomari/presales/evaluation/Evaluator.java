package com.yahyaelomari.presales.evaluation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.stereotype.Component;

import com.yahyaelomari.presales.answering.AnswerService;
import com.yahyaelomari.presales.answering.HybridRetriever;

/** Measures retrieval (free, no model) and answers (real model calls), separately. */
@Component
public class Evaluator {

	private final HybridRetriever retriever;

	private final AnswerService answers;

	public Evaluator(HybridRetriever retriever, AnswerService answers) {
		this.retriever = retriever;
		this.answers = answers;
	}

	public String retrievalReport() throws IOException {
		List<EvalCase> cases = EvalCase.load().stream().filter(c -> !c.isTrap()).toList();
		StringBuilder out = new StringBuilder("\nRETRIEVAL, no model call. Rank of the first correct chunk, - means not found.\n\n");
		out.append(String.format("%-22s %-11s %7s %7s%n", "question", "kind", "vector", "hybrid"));
		Map<HybridRetriever.Mode, List<Integer>> ranks = new LinkedHashMap<>();
		Map<String, List<Integer>> hybridByKind = new LinkedHashMap<>();
		Map<String, List<Integer>> vectorByKind = new LinkedHashMap<>();
		for (HybridRetriever.Mode mode : HybridRetriever.Mode.values()) {
			ranks.put(mode, new ArrayList<>());
		}
		for (EvalCase c : cases) {
			int vector = firstCorrectRank(c, HybridRetriever.Mode.VECTOR_ONLY);
			int hybrid = firstCorrectRank(c, HybridRetriever.Mode.HYBRID);
			ranks.get(HybridRetriever.Mode.VECTOR_ONLY).add(vector);
			ranks.get(HybridRetriever.Mode.HYBRID).add(hybrid);
			vectorByKind.computeIfAbsent(c.kind(), k -> new ArrayList<>()).add(vector);
			hybridByKind.computeIfAbsent(c.kind(), k -> new ArrayList<>()).add(hybrid);
			out.append(String.format("%-22s %-11s %7s %7s%n", c.id(), c.kind(), show(vector), show(hybrid)));
		}
		out.append('\n').append(String.format("%-14s %10s %10s %12s %12s%n", "kind", "vector hit", "hybrid hit", "vector MRR", "hybrid MRR"));
		for (String kind : hybridByKind.keySet()) {
			out.append(line(kind, RetrievalScore.of(vectorByKind.get(kind)), RetrievalScore.of(hybridByKind.get(kind))));
		}
		out.append(line("ALL", RetrievalScore.of(ranks.get(HybridRetriever.Mode.VECTOR_ONLY)), RetrievalScore.of(ranks.get(HybridRetriever.Mode.HYBRID))));
		return out.toString();
	}

	public String answerReport() throws IOException {
		List<EvalCase> cases = EvalCase.load();
		StringBuilder out = new StringBuilder("\nANSWERS, real model calls.\n\n");
		out.append(String.format("%-22s %-18s %-12s%n", "question", "status", "result"));
		int answerable = 0, citedRight = 0, verified = 0, traps = 0, refused = 0;
		for (EvalCase c : cases) {
			AnswerService.Answer answer = this.answers.answer(c.question(), c.collections());
			String result;
			if (c.isTrap()) {
				traps++;
				boolean ok = answer.status() == AnswerService.Status.NOT_FOUND;
				refused += ok ? 1 : 0;
				result = ok ? "refused" : "ANSWERED A TRAP: " + clip(answer.answer());
			}
			else {
				answerable++;
				boolean ok = answer.sources().stream().anyMatch(s -> s.cited() && c.matches(toDocument(s)));
				citedRight += ok ? 1 : 0;
				verified += (answer.status() == AnswerService.Status.VERIFIED) ? 1 : 0;
				result = ok ? "cited the right source" : "WRONG OR NO SOURCE CITED";
			}
			out.append(String.format("%-22s %-18s %s%n", c.id(), answer.status(), result));
		}
		out.append(String.format("%nCited the right source: %d/%d. Every sentence verified: %d/%d. Refused the traps: %d/%d.%n",
				citedRight, answerable, verified, answerable, refused, traps));
		return out.toString();
	}

	private int firstCorrectRank(EvalCase c, HybridRetriever.Mode mode) {
		Map<String, Object> context = new LinkedHashMap<>();
		context.put(HybridRetriever.MODE, mode);
		if (!c.collections().isEmpty()) {
			context.put(HybridRetriever.COLLECTIONS, c.collections());
		}
		List<Document> documents = this.retriever.retrieve(Query.builder().text(c.question()).context(context).build());
		for (int i = 0; i < documents.size(); i++) {
			if (c.matches(documents.get(i))) {
				return i + 1;
			}
		}
		return 0;
	}

	private static Document toDocument(AnswerService.Source s) {
		Map<String, Object> metadata = new LinkedHashMap<>();
		metadata.put("source", s.source());
		if (s.section() != null) {
			metadata.put("section", s.section());
		}
		if (s.url() != null) {
			metadata.put("url", s.url());
		}
		if (s.page() != null) {
			metadata.put("page", s.page());
		}
		if (s.itemId() != null) {
			metadata.put("item_id", s.itemId());
		}
		return new Document(s.text(), metadata);
	}

	private static String show(int rank) {
		return (rank == 0) ? "-" : String.valueOf(rank);
	}

	private static String clip(String text) {
		String value = String.valueOf(text).replace('\n', ' ');
		return (value.length() > 90) ? value.substring(0, 90) + "..." : value;
	}

	private static String line(String label, RetrievalScore vector, RetrievalScore hybrid) {
		return String.format("%-14s %5d/%-4d %5d/%-4d %12.2f %12.2f%n", label, vector.hits(), vector.questions(), hybrid.hits(),
				hybrid.questions(), vector.mrr(), hybrid.mrr());
	}

}
