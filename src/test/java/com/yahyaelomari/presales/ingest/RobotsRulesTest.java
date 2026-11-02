package com.yahyaelomari.presales.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RobotsRulesTest {

	@Test
	void honoursTheRulesForAllAgents() {
		RobotsRules rules = RobotsRules.parse("""
				User-agent: *
				Allow: /
				Disallow: /api/
				Disallow: /admin/
				""");

		assertThat(rules.allows("/docs/page")).isTrue();
		assertThat(rules.allows("/api/users")).isFalse();
		assertThat(rules.allows("/admin/")).isFalse();
	}

	@Test
	void ignoresRulesForOtherAgents() {
		RobotsRules rules = RobotsRules.parse("""
				User-agent: SomeBot
				Disallow: /

				User-agent: *
				Disallow: /private/
				""");

		assertThat(rules.allows("/page")).isTrue();
		assertThat(rules.allows("/private/x")).isFalse();
	}

	@Test
	void sharesRulesAcrossGroupedAgents() {
		RobotsRules rules = RobotsRules.parse("""
				User-agent: Other
				User-agent: *
				Disallow: /x/
				""");

		assertThat(rules.allows("/x/y")).isFalse();
	}

	@Test
	void theLongestRuleWins() {
		RobotsRules rules = RobotsRules.parse("""
				User-agent: *
				Disallow: /wp-admin/
				Allow: /wp-admin/admin-ajax.php
				""");

		assertThat(rules.allows("/wp-admin/admin-ajax.php")).isTrue();
		assertThat(rules.allows("/wp-admin/other")).isFalse();
	}

	@Test
	void understandsWildcardsAndEndAnchors() {
		RobotsRules rules = RobotsRules.parse("""
				User-agent: *
				Disallow: /*.pdf$
				Disallow: /blog/topic/*
				""");

		assertThat(rules.allows("/a/file.pdf")).isFalse();
		assertThat(rules.allows("/a/file.pdf.html")).isTrue();
		assertThat(rules.allows("/blog/topic/x")).isFalse();
		assertThat(rules.allows("/blog/post")).isTrue();
	}

	@Test
	void anEmptyDisallowAllowsEverything() {
		assertThat(RobotsRules.parse("User-agent: *\nDisallow:\n").allows("/anything")).isTrue();
	}

}
