package com.yahyaelomari.presales.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** The rules for all user agents from a robots.txt. The longest matching rule wins, as in the standard. */
final class RobotsRules {

	private record Rule(boolean allow, String path, Pattern pattern) {
	}

	private final List<Rule> rules;

	private RobotsRules(List<Rule> rules) {
		this.rules = rules;
	}

	static RobotsRules allowAll() {
		return new RobotsRules(List.of());
	}

	static RobotsRules parse(String robots) {
		List<Rule> rules = new ArrayList<>();
		boolean inStarGroup = false;
		boolean lastWasAgent = false;
		for (String raw : robots.split("\\R")) {
			String line = raw.replaceFirst("#.*", "").strip();
			int colon = line.indexOf(':');
			if (colon < 0) {
				continue;
			}
			String key = line.substring(0, colon).strip().toLowerCase();
			String value = line.substring(colon + 1).strip();
			if (key.equals("user-agent")) {
				boolean star = value.equals("*");
				inStarGroup = lastWasAgent ? (inStarGroup || star) : star;
				lastWasAgent = true;
				continue;
			}
			lastWasAgent = false;
			if (inStarGroup && (key.equals("allow") || key.equals("disallow")) && !value.isEmpty()) {
				rules.add(new Rule(key.equals("allow"), value, toPattern(value)));
			}
		}
		return new RobotsRules(rules);
	}

	boolean allows(String path) {
		Rule best = null;
		for (Rule rule : this.rules) {
			if (rule.pattern().matcher(path).lookingAt()
					&& (best == null || rule.path().length() > best.path().length()
							|| (rule.path().length() == best.path().length() && rule.allow()))) {
				best = rule;
			}
		}
		return best == null || best.allow();
	}

	private static Pattern toPattern(String path) {
		boolean anchored = path.endsWith("$");
		String body = anchored ? path.substring(0, path.length() - 1) : path;
		StringBuilder regex = new StringBuilder();
		for (String part : body.split("\\*", -1)) {
			regex.append(Pattern.quote(part)).append(".*");
		}
		regex.setLength(regex.length() - 2);
		return Pattern.compile(regex + (anchored ? "$" : ""));
	}

}
