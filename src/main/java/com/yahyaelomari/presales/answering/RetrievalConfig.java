package com.yahyaelomari.presales.answering;

import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class RetrievalConfig {

	@Bean
	DocumentRetriever documentRetriever(VectorStore vectorStore, RetrievalProperties properties) {
		return VectorStoreDocumentRetriever.builder()
			.vectorStore(vectorStore)
			.topK(properties.topK())
			.similarityThreshold(properties.minSimilarity())
			.build();
	}

}
