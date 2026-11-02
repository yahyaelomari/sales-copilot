package com.yahyaelomari.presales.evaluation;

import java.util.List;

/**
 * Scores a list of first-correct ranks, where 0 means the right source never came back.
 * Hit rate: how often it came back at all. MRR: how high it came, the average of 1/rank.
 */
record RetrievalScore(int questions, int hits, double hitRate, double mrr) {

	static RetrievalScore of(List<Integer> firstCorrectRanks) {
		int hits = 0;
		double reciprocal = 0;
		for (int rank : firstCorrectRanks) {
			if (rank > 0) {
				hits++;
				reciprocal += 1.0 / rank;
			}
		}
		int n = firstCorrectRanks.size();
		return new RetrievalScore(n, hits, (n == 0) ? 0 : (double) hits / n, (n == 0) ? 0 : reciprocal / n);
	}

}
