package com.yahyaelomari.presales.claude;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A Spring AI chat model that runs {@code claude -p} headless, so the subscription works
 * under ChatClient and advisors with no API key. The CLI gets no tools: it can only write
 * text, whatever a retrieved document or a user asks it to do.
 */
@Component
public class ClaudeCliChatModel implements ChatModel {

	private static final int MAX_STDERR_CHARS = 4000;

	private static final Duration WATCHDOG_TICK = Duration.ofMillis(100);

	private final ClaudeCliProperties properties;

	private final JsonMapper json;

	private final Path workDir;

	public ClaudeCliChatModel(ClaudeCliProperties properties, JsonMapper json) {
		this.properties = properties;
		this.json = json;
		try {
			// An empty folder: no project CLAUDE.md or settings can apply to the run.
			this.workDir = Files.createTempDirectory("presales-claude");
			this.workDir.toFile().deleteOnExit();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot create the CLI working folder", ex);
		}
	}

	@Override
	public ChatResponse call(Prompt prompt) {
		Outcome outcome = new Run(prompt).execute(delta -> {
		});
		return response(outcome.text(), outcome);
	}

	@Override
	public Flux<ChatResponse> stream(Prompt prompt) {
		return Flux.<ChatResponse>create(sink -> {
			Run run = new Run(prompt);
			sink.onDispose(run::kill);
			try {
				StringBuilder streamed = new StringBuilder();
				Outcome outcome = run.execute(delta -> {
					streamed.append(delta);
					sink.next(response(delta, null));
				});
				// The last chunk carries the usage, and the text if no partial events came.
				sink.next(response(streamed.isEmpty() ? outcome.text() : "", outcome));
				sink.complete();
			}
			catch (RuntimeException ex) {
				sink.error(ex);
			}
		}).subscribeOn(Schedulers.boundedElastic());
	}

	/** Package visible for tests. */
	List<String> arguments(Prompt prompt) {
		List<String> args = new ArrayList<>(List.of(this.properties.command(), "-p", "--output-format", "stream-json",
				"--verbose", "--include-partial-messages", "--tools", "", "--strict-mcp-config", "--setting-sources",
				"project", "--settings", "{\"autoMemoryEnabled\":false}", "--disable-slash-commands",
				"--no-session-persistence", "--model", model(prompt)));
		String system = prompt.getInstructions()
			.stream()
			.filter(m -> m.getMessageType() == MessageType.SYSTEM)
			.map(Message::getText)
			.collect(Collectors.joining("\n\n"));
		if (!system.isEmpty()) {
			args.add("--system-prompt");
			args.add(system);
		}
		return args;
	}

	/** Package visible for tests. */
	static void cleanEnvironment(Map<String, String> env) {
		// An API key would silently switch billing away from the subscription.
		env.remove("ANTHROPIC_API_KEY");
		env.remove("ANTHROPIC_AUTH_TOKEN");
		// When started from inside a Claude Code session, its variables must not leak in.
		env.keySet()
			.removeIf(key -> key.equals("CLAUDECODE") || key.equals("CLAUDE_PID") || key.equals("CLAUDE_EFFORT")
					|| key.startsWith("CLAUDE_CODE_") || key.startsWith("CLAUDE_AGENT_"));
	}

	private String model(Prompt prompt) {
		String requested = (prompt.getOptions() != null) ? prompt.getOptions().getModel() : null;
		return (requested != null) ? requested : this.properties.model();
	}

	private static String userText(Prompt prompt) {
		List<Message> messages = prompt.getInstructions()
			.stream()
			.filter(m -> m.getMessageType() != MessageType.SYSTEM)
			.toList();
		if (messages.isEmpty()) {
			throw new IllegalArgumentException("The prompt has no user message");
		}
		if (messages.size() == 1) {
			return messages.getFirst().getText();
		}
		return messages.stream()
			.map(m -> m.getMessageType().getValue() + ": " + m.getText())
			.collect(Collectors.joining("\n\n"));
	}

	private static ChatResponse response(String text, Outcome outcome) {
		ChatResponseMetadata.Builder metadata = ChatResponseMetadata.builder();
		if (outcome != null) {
			metadata.model(outcome.model()).usage(new DefaultUsage(outcome.inputTokens(), outcome.outputTokens()));
		}
		return new ChatResponse(List.of(new Generation(new AssistantMessage(text))), metadata.build());
	}

	private record Outcome(String text, String model, int inputTokens, int outputTokens) {
	}

	/** One CLI process, from start to exit. */
	private final class Run {

		private final Prompt prompt;

		private volatile Process process;

		private volatile boolean killed;

		private volatile String killReason;

		private volatile long lastActivity = System.nanoTime();

		Run(Prompt prompt) {
			this.prompt = prompt;
		}

		Outcome execute(Consumer<String> onDelta) {
			String stdin = userText(this.prompt);
			this.process = start();
			Thread writer = Thread.startVirtualThread(() -> writeStdin(stdin));
			StringBuilder stderr = new StringBuilder();
			Thread errors = Thread.startVirtualThread(() -> readStderr(stderr));
			Thread watchdog = Thread.startVirtualThread(this::killOnTimeout);
			try {
				Outcome outcome = readEvents(onDelta);
				int exit = this.process.waitFor();
				writer.join();
				errors.join();
				if (this.killReason != null) {
					throw new ClaudeCliException(this.killReason);
				}
				if (exit != 0) {
					throw new ClaudeCliException("The Claude CLI exited with code " + exit + ": " + stderr);
				}
				if (outcome == null) {
					throw new ClaudeCliException("The Claude CLI ended without a result: " + stderr);
				}
				return outcome;
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new ClaudeCliException("Interrupted while waiting for the Claude CLI", ex);
			}
			finally {
				watchdog.interrupt();
				kill();
			}
		}

		void kill() {
			Process running = this.process;
			if (running != null && running.isAlive()) {
				this.killed = true;
				running.descendants().forEach(ProcessHandle::destroyForcibly);
				running.destroyForcibly();
			}
		}

		private Process start() {
			ProcessBuilder builder = new ProcessBuilder(arguments(this.prompt)).directory(ClaudeCliChatModel.this.workDir.toFile());
			cleanEnvironment(builder.environment());
			// The CLI starts with "env node", and node sits beside it.
			Path bin = Path.of(ClaudeCliChatModel.this.properties.command()).getParent();
			if (bin != null) {
				builder.environment().merge("PATH", bin.toString(), (path, dir) -> dir + ":" + path);
			}
			try {
				return builder.start();
			}
			catch (IOException ex) {
				throw new ClaudeCliException("Cannot start the Claude CLI at " + ClaudeCliChatModel.this.properties.command(), ex);
			}
		}

		// The prompt goes through stdin: arguments have a size limit, and text starting
		// with a dash could be read as a flag. Closing stdin also avoids the CLI's wait for input.
		private void writeStdin(String text) {
			try (OutputStream stdin = this.process.getOutputStream()) {
				stdin.write(text.getBytes(StandardCharsets.UTF_8));
			}
			catch (IOException ex) {
				// The process died first. Its exit code tells the real story.
			}
		}

		private void readStderr(StringBuilder stderr) {
			try (BufferedReader reader = this.process.errorReader(StandardCharsets.UTF_8)) {
				String line;
				while ((line = reader.readLine()) != null) {
					if (stderr.length() < MAX_STDERR_CHARS) {
						stderr.append(line).append('\n');
					}
				}
			}
			catch (IOException ex) {
				// Killed while reading: nothing more to collect.
			}
		}

		// Two limits: a long answer that keeps streaming is fine, a call that went silent is stalled.
		private void killOnTimeout() {
			Duration total = ClaudeCliChatModel.this.properties.timeout();
			Duration idle = ClaudeCliChatModel.this.properties.idleTimeout();
			long start = System.nanoTime();
			try {
				while (true) {
					Thread.sleep(WATCHDOG_TICK);
					long now = System.nanoTime();
					if (now - start > total.toNanos()) {
						this.killReason = "The Claude CLI timed out after " + total;
						break;
					}
					if (now - this.lastActivity > idle.toNanos()) {
						this.killReason = "The Claude CLI stalled: no output for " + idle;
						break;
					}
				}
				kill();
			}
			catch (InterruptedException ex) {
				// Finished in time.
			}
		}

		private Outcome readEvents(Consumer<String> onDelta) {
			Outcome outcome = null;
			try (BufferedReader reader = new BufferedReader(
					new InputStreamReader(this.process.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = reader.readLine()) != null) {
					this.lastActivity = System.nanoTime();
					JsonNode event = parse(line);
					if (event == null) {
						continue;
					}
					switch (event.path("type").asString("")) {
						case "system" -> checkNoCapabilities(event);
						case "stream_event" -> {
							JsonNode delta = event.path("event").path("delta");
							if (delta.path("type").asString("").equals("text_delta")) {
								onDelta.accept(delta.path("text").asString(""));
							}
						}
						case "result" -> outcome = toOutcome(event);
						default -> {
						}
					}
				}
			}
			catch (IOException ex) {
				if (!this.killed) {
					throw new ClaudeCliException("Lost the connection to the Claude CLI", ex);
				}
			}
			return outcome;
		}

		private JsonNode parse(String line) {
			try {
				return line.isBlank() ? null : ClaudeCliChatModel.this.json.readTree(line);
			}
			catch (JacksonException ex) {
				return null;
			}
		}

		// Trust the flags, but check them: a run that reports tools or connectors is refused.
		private void checkNoCapabilities(JsonNode event) {
			if (event.path("subtype").asString("").equals("init")
					&& (!event.path("tools").isEmpty() || !event.path("mcp_servers").isEmpty())) {
				this.killReason = "Refused: the Claude CLI reported tools or connectors, it must have none";
				kill();
			}
		}

		private Outcome toOutcome(JsonNode event) {
			if (event.path("is_error").asBoolean(false) || !event.path("subtype").asString("").equals("success")) {
				throw new ClaudeCliException("The Claude CLI reported an error: " + event.path("result").asString(event.path("subtype").asString("")));
			}
			String model = event.path("modelUsage").propertyNames().stream().findFirst().orElse(ClaudeCliChatModel.this.properties.model());
			JsonNode usage = event.path("usage");
			return new Outcome(event.path("result").asString(""), model, usage.path("input_tokens").asInt(0),
					usage.path("output_tokens").asInt(0));
		}

	}

}
