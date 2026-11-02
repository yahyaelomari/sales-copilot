package com.yahyaelomari.presales.mapping;

import java.util.List;

/** One reviewed row of the chain: finding, control, weakness, regulation, business impact. */
public record FindingMapping(String id, String finding, List<String> aliases, String masvs, String cwe, List<String> top10,
		List<String> pciDss, String law0908, String gdpr, String severity, String businessImpact, String fix) {
}
