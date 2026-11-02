package com.yahyaelomari.presales.knowledge;

import java.util.Arrays;
import java.util.Optional;

/** The closed list of collections. Filters only ever accept these values, never free text. */
public enum KnowledgeCollection {

	PRODUCT, DOMAIN, COMPLIANCE, COMPETITORS, CUSTOMERS, PLAYBOOK, ME;

	public String key() {
		return name().toLowerCase();
	}

	public static Optional<KnowledgeCollection> fromKey(String key) {
		return Arrays.stream(values()).filter(c -> c.key().equals(key)).findFirst();
	}

}
