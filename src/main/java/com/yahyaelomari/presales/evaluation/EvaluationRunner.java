package com.yahyaelomari.presales.evaluation;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Runs from the command line, then the app exits: scripts/evaluate.sh [answers] */
@Component
@ConditionalOnProperty("evaluate")
class EvaluationRunner implements ApplicationRunner {

	private final Evaluator evaluator;

	EvaluationRunner(Evaluator evaluator) {
		this.evaluator = evaluator;
	}

	@Override
	public void run(ApplicationArguments args) throws Exception {
		System.out.println(this.evaluator.retrievalReport());
		if ("answers".equals(args.getOptionValues("evaluate").getFirst())) {
			System.out.println(this.evaluator.answerReport());
		}
	}

}
