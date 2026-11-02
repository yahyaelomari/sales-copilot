package com.yahyaelomari.presales.answering;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("presales.retrieval")
public record RetrievalProperties(int topK, double minSimilarity, int rerankCandidates, String rerankModel) {
}
