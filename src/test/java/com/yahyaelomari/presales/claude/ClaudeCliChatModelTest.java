package com.yahyaelomari.presales.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import reactor.core.Disposable;
import tools.jackson.databind.json.JsonMapper;

/** Runs against fake CLI scripts that replay a real recording: free, fast and repeatable. */
class ClaudeCliChatModelTest {

	private static final Path RECORDING = Path.of("src/test/resources/claude/success.jsonl").toAbsolutePath();

	@TempDir
	Path dir;

	private Path argsFile;

	private Path stdinFile;

	private Path cwdFile;

	private Path pidFile;

	@BeforeEach
	void paths() {
		this.argsFile = this.dir.resolve("args");
		this.stdinFile = this.dir.resolve("stdin");
		this.cwdFile = this.dir.resolve("cwd");
		this.pidFile = this.dir.resolve("pid");
	}

	@Test
	void callReturnsTheAnswerModelAndUsage() throws Exception {
		ChatResponse response = model(replay()).call(new Prompt("ping"));

		assertThat(response.getResult().getOutput().getText()).isEqualTo("PONG");
		assertThat(response.getMetadata().getModel()).isEqualTo("claude-haiku-5-5");
		assertThat(response.getMetadata().getUsage().getCompletionTokens()).isEqualTo(5);
	}

	@Test
	void runsLockedDownWithThePromptOnStdin() throws Exception {
		String hostile = "--dangerously-skip-permissions; rm -rf /";
		model(replay()).call(new Prompt(List.of(new SystemMessage("the rules"), new UserMessage(hostile))));

		List<String> args = Files.readAllLines(this.argsFile);
		assertThat(args).containsSequence("--tools", "");
		assertThat(args).containsSequence("--setting-sources", "project");
		assertThat(args).containsSequence("--system-prompt", "the rules");
		assertThat(args).containsSequence("--model", "sonnet");
		assertThat(args).contains("-p", "--strict-mcp-config", "--disable-slash-commands", "--no-session-persistence");
		assertThat(args).doesNotContain(hostile);
		assertThat(Files.readString(this.stdinFile)).isEqualTo(hostile);
	}

	@Test
	void runsInAnEmptyFolderSoNoProjectSettingsApply() throws Exception {
		model(replay()).call(new Prompt("ping"));

		Path cwd = Path.of(Files.readString(this.cwdFile).trim());
		assertThat(cwd.toAbsolutePath()).isNotEqualTo(Path.of("").toAbsolutePath());
		try (var files = Files.list(cwd)) {
			assertThat(files).isEmpty();
		}
	}

	@Test
	void aLargePromptIsDeliveredWhole() throws Exception {
		String large = "x".repeat(400_000);
		model(replay()).call(new Prompt(large));

		assertThat(Files.size(this.stdinFile)).isEqualTo(400_000);
	}

	@Test
	void streamEmitsEachPieceThenTheUsage() throws Exception {
		List<ChatResponse> chunks = model(replay()).stream(new Prompt("ping")).collectList().block(Duration.ofSeconds(10));

		assertThat(chunks).hasSize(3);
		assertThat(chunks.get(0).getResult().getOutput().getText()).isEqualTo("PO");
		assertThat(chunks.get(1).getResult().getOutput().getText()).isEqualTo("NG");
		assertThat(chunks.get(2).getResult().getOutput().getText()).isEmpty();
		assertThat(chunks.get(2).getMetadata().getUsage().getCompletionTokens()).isEqualTo(5);
	}

	@Test
	void worksThroughSpringAiChatClient() throws Exception {
		ChatClient client = ChatClient.create(model(replay()));

		assertThat(client.prompt().system("rules").user("ping").call().content()).isEqualTo("PONG");
		assertThat(client.prompt().user("ping").stream().content().collectList().block(Duration.ofSeconds(10)))
			.containsSubsequence("PO", "NG");
		assertThat(Files.readAllLines(this.argsFile)).doesNotContain("--system-prompt");
	}

	@Test
	void ignoresLinesThatAreNotJson() throws Exception {
		String script = "echo 'some warning'\necho '{broken'\ncat " + RECORDING;

		assertThat(model(fake(script)).call(new Prompt("ping")).getResult().getOutput().getText()).isEqualTo("PONG");
	}

	@Test
	void failedExitReportsTheCodeAndStderr() throws Exception {
		assertThatThrownBy(() -> model(fake("echo 'not logged in' >&2\nexit 3")).call(new Prompt("ping")))
			.isInstanceOf(ClaudeCliException.class)
			.hasMessageContaining("code 3")
			.hasMessageContaining("not logged in");
	}

	@Test
	void anErrorResultIsAnErrorEvenWithExitZero() throws Exception {
		String line = "{\"type\":\"result\",\"subtype\":\"success\",\"is_error\":true,\"result\":\"You have hit your limit\"}";

		assertThatThrownBy(() -> model(fake("echo '" + line + "'")).call(new Prompt("ping")))
			.isInstanceOf(ClaudeCliException.class)
			.hasMessageContaining("You have hit your limit");
	}

	@Test
	void noResultIsAnError() throws Exception {
		assertThatThrownBy(() -> model(fake("echo '{\"type\":\"assistant\"}'")).call(new Prompt("ping")))
			.isInstanceOf(ClaudeCliException.class)
			.hasMessageContaining("without a result");
	}

	@Test
	void aMissingCommandIsAClearError() {
		ClaudeCliChatModel model = model(this.dir.resolve("no-such-claude"));

		assertThatThrownBy(() -> model.call(new Prompt("ping"))).isInstanceOf(ClaudeCliException.class)
			.hasMessageContaining("Cannot start");
	}

	@Test
	void timeoutKillsTheProcessAndItsChildren() throws Exception {
		Path script = fake("sleep 60 &\necho $! > " + this.pidFile + "\nwait");
		ClaudeCliChatModel model = new ClaudeCliChatModel(
				new ClaudeCliProperties(script.toString(), "sonnet", Duration.ofMillis(500), Duration.ofSeconds(30)), JsonMapper.builder().build());

		long start = System.nanoTime();
		assertThatThrownBy(() -> model.call(new Prompt("ping"))).isInstanceOf(ClaudeCliException.class)
			.hasMessageContaining("timed out");

		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
		assertChildDead();
	}

	@Test
	void aStalledCallIsStoppedEarlyWithAClearMessage() throws Exception {
		Path script = fake("echo '{\"type\":\"system\",\"subtype\":\"status\"}'\nsleep 60 &\necho $! > " + this.pidFile + "\nwait");
		ClaudeCliChatModel model = new ClaudeCliChatModel(
				new ClaudeCliProperties(script.toString(), "sonnet", Duration.ofSeconds(30), Duration.ofMillis(500)), JsonMapper.builder().build());

		long start = System.nanoTime();
		assertThatThrownBy(() -> model.call(new Prompt("ping"))).isInstanceOf(ClaudeCliException.class).hasMessageContaining("stalled");

		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
		assertChildDead();
	}

	@Test
	void aSlowAnswerThatKeepsStreamingIsNotStopped() throws Exception {
		String delta = "{\"type\":\"stream_event\",\"event\":{\"delta\":{\"type\":\"text_delta\",\"text\":\"x\"}}}";
		String body = "for i in 1 2 3 4 5 6; do echo '" + delta + "'; sleep 0.2; done\ncat " + RECORDING;
		ClaudeCliChatModel model = new ClaudeCliChatModel(
				new ClaudeCliProperties(fake(body).toString(), "sonnet", Duration.ofSeconds(30), Duration.ofMillis(800)), JsonMapper.builder().build());

		assertThat(model.call(new Prompt("ping")).getResult().getOutput().getText()).isEqualTo("PONG");
	}

	@Test
	void cancellingAStreamKillsTheProcess() throws Exception {
		String delta = "{\"type\":\"stream_event\",\"event\":{\"delta\":{\"type\":\"text_delta\",\"text\":\"hi\"}}}";
		Path script = fake("echo '" + delta + "'\nsleep 60 &\necho $! > " + this.pidFile + "\nwait");
		Disposable subscription = model(script).stream(new Prompt("ping")).subscribe();

		for (int i = 0; i < 100 && (!Files.exists(this.pidFile) || Files.size(this.pidFile) == 0); i++) {
			Thread.sleep(50);
		}
		subscription.dispose();

		assertChildDead();
	}

	@Test
	void refusesARunThatReportsTools() throws Exception {
		String init = "{\"type\":\"system\",\"subtype\":\"init\",\"tools\":[\"Bash\"],\"mcp_servers\":[]}";

		assertThatThrownBy(() -> model(fake("echo '" + init + "'\ncat " + RECORDING + "\nsleep 60")).call(new Prompt("ping")))
			.isInstanceOf(ClaudeCliException.class)
			.hasMessageContaining("Refused");
	}

	@Test
	void refusesARunThatReportsConnectors() throws Exception {
		String init = "{\"type\":\"system\",\"subtype\":\"init\",\"tools\":[],\"mcp_servers\":[{\"name\":\"gmail\"}]}";

		assertThatThrownBy(() -> model(fake("echo '" + init + "'\ncat " + RECORDING)).call(new Prompt("ping")))
			.isInstanceOf(ClaudeCliException.class)
			.hasMessageContaining("Refused");
	}

	@Test
	void anApiKeyAndSessionVariablesNeverReachTheCli() {
		Map<String, String> env = new HashMap<>(Map.of("ANTHROPIC_API_KEY", "k", "ANTHROPIC_AUTH_TOKEN", "t", "CLAUDECODE",
				"1", "CLAUDE_CODE_SESSION_ID", "s", "CLAUDE_AGENT_SDK_VERSION", "v", "CLAUDE_CONFIG_DIR", "/c", "PATH", "/bin"));

		ClaudeCliChatModel.cleanEnvironment(env);

		assertThat(env).containsOnlyKeys("CLAUDE_CONFIG_DIR", "PATH");
	}

	private void assertChildDead() throws Exception {
		long pid = Long.parseLong(Files.readString(this.pidFile).trim());
		for (int i = 0; i < 100 && ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false); i++) {
			Thread.sleep(50);
		}
		assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)).isFalse();
	}

	private ClaudeCliChatModel model(Path command) {
		return new ClaudeCliChatModel(new ClaudeCliProperties(command.toString(), "sonnet", Duration.ofSeconds(20), Duration.ofSeconds(20)),
				JsonMapper.builder().build());
	}

	/** Records how it was called, then replays the real CLI output. */
	private Path replay() throws IOException {
		return fake("""
				printf '%%s\\n' "$@" > %s
				cat > %s
				pwd > %s
				cat %s
				""".formatted(this.argsFile, this.stdinFile, this.cwdFile, RECORDING));
	}

	private Path fake(String body) throws IOException {
		Path script = this.dir.resolve("fake-claude");
		Files.writeString(script, "#!/usr/bin/env bash\n" + body + "\n");
		Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
		return script;
	}

}
