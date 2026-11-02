package com.yahyaelomari.presales.claude;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class ClaudeCliWiringTest {

	@Autowired
	ChatModel chatModel;

	@Test
	void theAppUsesTheCliModelWithTheConfiguredCommandAndModel() {
		assertThat(this.chatModel).isInstanceOf(ClaudeCliChatModel.class);

		List<String> args = ((ClaudeCliChatModel) this.chatModel).arguments(new Prompt("x"));

		assertThat(Files.isExecutable(Path.of(args.getFirst()))).isTrue();
		assertThat(args).containsSequence("--model", "sonnet");
	}

}
