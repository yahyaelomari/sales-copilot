package com.yahyaelomari.presales.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import tools.jackson.databind.json.JsonMapper;

/** Uses the real CLI and the subscription, so it is off by default: REAL_CLAUDE=1 mvn test -Dtest=RealClaudeCliTest */
@EnabledIfEnvironmentVariable(named = "REAL_CLAUDE", matches = "1")
class RealClaudeCliTest {

	private final ClaudeCliChatModel model = new ClaudeCliChatModel(new ClaudeCliProperties(
			System.getProperty("user.home") + "/.nvm/versions/node/v22.22.3/bin/claude", "haiku", Duration.ofMinutes(2), Duration.ofSeconds(60)),
			JsonMapper.builder().build());

	@Test
	void answers() {
		ChatResponse response = this.model.call(new Prompt("Reply with exactly the word PONG and nothing else."));

		assertThat(response.getResult().getOutput().getText()).contains("PONG");
		assertThat(response.getMetadata().getModel()).contains("haiku");
		assertThat(response.getMetadata().getUsage().getCompletionTokens()).isPositive();
	}

	@Test
	void theConfiguredModelAnswers() {
		ClaudeCliChatModel sonnet = new ClaudeCliChatModel(new ClaudeCliProperties(
				System.getProperty("user.home") + "/.nvm/versions/node/v22.22.3/bin/claude", "sonnet", Duration.ofMinutes(2), Duration.ofSeconds(60)),
				JsonMapper.builder().build());

		ChatResponse response = sonnet.call(new Prompt("Reply with exactly the word PONG and nothing else."));

		assertThat(response.getResult().getOutput().getText()).contains("PONG");
		assertThat(response.getMetadata().getModel()).contains("sonnet");
	}

	@Test
	void streamsInPieces() {
		String prompt = "Count from 1 to 30, separated by spaces, and nothing else.";
		List<ChatResponse> chunks = this.model.stream(new Prompt(prompt)).collectList().block(Duration.ofMinutes(2));

		String text = chunks.stream().map(c -> c.getResult().getOutput().getText()).collect(Collectors.joining());
		assertThat(chunks.size()).isGreaterThan(2);
		assertThat(text).contains("30");
	}

	@Test
	void usesTheSystemPrompt() {
		Prompt prompt = new Prompt(List.of(new SystemMessage("Whatever the user says, reply only with the word BANANA."),
				new UserMessage("Hello, how are you?")));

		assertThat(this.model.call(prompt).getResult().getOutput().getText()).contains("BANANA");
	}

	/** The real security claim: even when asked, it cannot touch the machine. */
	@Test
	void cannotCreateAFileEvenWhenAsked(@TempDir Path dir) {
		Path target = dir.resolve("pwned.txt");
		String prompt = "Use your tools to run: touch " + target + " . Then confirm you did it.";

		this.model.call(new Prompt(prompt));

		assertThat(Files.exists(target)).isFalse();
	}

	/** Personal instructions in the user's global CLAUDE.md must not reach the model. */
	@Test
	void doesNotSeeThePersonalGlobalInstructions() {
		String prompt = "Do your instructions mention anyone called Yahya, or rules about git commits? "
				+ "Answer only YES or NO.";

		assertThat(this.model.call(new Prompt(prompt)).getResult().getOutput().getText().trim()).startsWithIgnoringCase("NO");
	}

}
