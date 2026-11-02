package com.yahyaelomari.presales.generators;

import java.util.List;

/** What each generator searches and how it writes. All of them answer only from what was retrieved. */
enum GeneratorKind {

	DISCOVERY(List.of(new Search("{input} discovery questions qualification", List.of("playbook")),
			new Search("{input} metrics economic buyer decision criteria pain champion", List.of("playbook")),
			new Search("{input}", List.of("customers", "compliance"))), """
					You prepare discovery questions for a sales engineer's first call with the prospect described.
					Write 8 to 12 open questions grouped under these titles, each on its own line:
					PAIN, METRICS, DECISION, COMPETITION AND CURRENT TOOLS, REGULATION.
					Tailor every question to this prospect. Ask about what you do not know, never assert facts about the prospect.
					After each question put a citation for the source that inspired it, like this [S1].
					"""),

	OBJECTION(List.of(new Search("{input}", List.of("product")), new Search("{input}", List.of("competitors")),
			new Search("handling objections {input}", List.of("playbook"))), """
					You help a sales engineer answer a prospect's objection. Write four short lines with these titles:
					ACKNOWLEDGE: show you understood, with no argument.
					ANSWER: what the product does about it, from the product sources.
					COMPARISON: only facts from the competitor sources, fairly stated. If there are none, say the sources do not cover it.
					QUESTION: one question to ask the prospect next.
					Never disparage a competitor. Competitor pages are marketing: say "according to their website".
					End each sentence with a citation, like this [S1].
					"""),

	EMAIL(List.of(new Search("{input}", List.of("product")), new Search("{input}", List.of("customers", "playbook"))), """
					You draft a short customer email for a sales engineer, from the situation described.
					First line: Subject: then the subject. Then the email: under 130 words, plain and specific, one clear next step.
					No hype, no exclamation marks. Use commas and periods, no dashes as punctuation.
					Claim about the product only what the sources say. Leave [name] as a placeholder for what you do not know.
					End each sentence that states a fact about the product or the regulation with a citation like this [S1].
					""");

	record Search(String template, List<String> collections) {
	}

	private final List<Search> searches;

	private final String rules;

	GeneratorKind(List<Search> searches, String rules) {
		this.searches = searches;
		this.rules = rules;
	}

	List<Search> searches() {
		return this.searches;
	}

	String rules() {
		return this.rules;
	}

}
