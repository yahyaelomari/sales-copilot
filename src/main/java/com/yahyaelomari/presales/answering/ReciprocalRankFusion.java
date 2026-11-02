package com.yahyaelomari.presales.answering;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Merges ranked lists using only each item's position, because the scores of vector and
 * keyword search are on different scales and cannot be added. Items that several lists agree
 * on rise to the top.
 */
final class ReciprocalRankFusion {

	/** The usual constant: it stops the first rank from dominating. */
	private static final int K = 60;

	private ReciprocalRankFusion() {
	}

	static List<String> fuse(List<List<String>> rankings) {
		Map<String, Double> scores = new LinkedHashMap<>();
		for (List<String> ranking : rankings) {
			for (int i = 0; i < ranking.size(); i++) {
				scores.merge(ranking.get(i), 1.0 / (K + i + 1), Double::sum);
			}
		}
		return scores.entrySet()
			.stream()
			.sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
			.map(Map.Entry::getKey)
			.toList();
	}

}
