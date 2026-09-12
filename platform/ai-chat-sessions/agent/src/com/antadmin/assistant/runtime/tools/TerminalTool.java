package com.antadmin.assistant.runtime.tools;

import com.antadmin.assistant.protocol.Frames;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.protocol.ToolApprovalRecord;
import com.antadmin.assistant.runtime.Sink;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import com.google.adk.tools.Annotations;
import com.google.adk.tools.ToolContext;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Workspace command tool named {@code terminal_exec}. It runs one local non-interactive command in
 * the workspace. It does not keep a shell or accept further input.
 */
public final class TerminalTool {

  public static final String NAME = "terminal_exec";
  static final Duration CONFIRMATION_TIMEOUT = Duration.ofMinutes(10);
  static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(15);
  static final Duration MAX_TIMEOUT = Duration.ofSeconds(120);
  static final int MAX_COMMAND_LENGTH = 32 * 1024;
  static final int MAX_OUTPUT_BYTES = 256 * 1024;

  private final Path workspace;
  private final ConfirmationRegistry confirmations;
  private final String taskId;
  private final boolean requireConfirmation;
  private final Sink sink;
  private final CommandRunner runner;

  public TerminalTool(
      Path workspace,
      ConfirmationRegistry confirmations,
      String taskId,
      boolean requireConfirmation,
      Sink sink) {
    this(workspace, confirmations, taskId, requireConfirmation, sink, TerminalTool::runProcess);
  }

  TerminalTool(
      Path workspace,
      ConfirmationRegistry confirmations,
      String taskId,
      boolean requireConfirmation,
      Sink sink,
      CommandRunner runner) {
    this.workspace = workspace;
    this.confirmations = confirmations;
    this.taskId = taskId == null ? "" : taskId;
    this.requireConfirmation = requireConfirmation;
    this.sink = sink;
    this.runner = runner == null ? TerminalTool::runProcess : runner;
  }

  /**
   * Runs one command in the workspace.
   *
   * @param command the shell command
   * @param workingDir optional directory relative to the workspace root
   * @param timeoutSeconds optional timeout in seconds, from 3 to 120
   */
  public Map<String, Object> terminal_exec(
      @Annotations.Schema(
              name = "command",
              description = "One local non-interactive command. Do not use an interactive shell.")
          String command,
      @Annotations.Schema(
              name = "workingDir",
              description = "Working directory. Relative paths use the workspace root.",
              optional = true)
          String workingDir,
      @Annotations.Schema(
              name = "timeoutSeconds",
              description = "Timeout in seconds. The default is 15. The maximum is 120.",
              optional = true)
          Integer timeoutSeconds,
      @Annotations.Schema(name = "toolContext", description = "ADK tool context", optional = true)
          ToolContext toolContext) {
    Integer seconds = timeoutSecondsOf(timeoutSeconds);
    Map<String, Object> args = argsOf(command, workingDir, seconds);
    Map<String, Object> rejected = awaitConfirmation(toolContext, args);
    if (rejected != null) {
      return rejected;
    }
    return execute(command, workingDir, seconds);
  }

  Map<String, Object> execute(String command, String workingDir, Integer timeoutSeconds) {
    String trimmed = command == null ? "" : command.trim();
    if (trimmed.isEmpty()) {
      return error("", "", "command is required", -1);
    }
    if (trimmed.length() > MAX_COMMAND_LENGTH) {
      return error(trimmed, "", "command is too long", -1);
    }
    if (workspace == null) {
      return error(trimmed, workingDir == null ? "" : workingDir, "workspace root is missing", -1);
    }
    Path cwd = resolveWorkingDirectory(workingDir);
    if (cwd == null) {
      return error(trimmed, workingDir == null ? "" : workingDir, "working directory is outside the workspace", -1);
    }
    if (!Files.isDirectory(cwd)) {
      return error(trimmed, cwd.toString(), "working directory does not exist", -1);
    }
    Duration timeout = timeoutOf(timeoutSeconds);
    long started = System.nanoTime();
    CommandResult ran;
    try {
      ran = runner.run(trimmed, cwd, timeout);
    } catch (IOException error) {
      return error(trimmed, cwd.toString(), "cannot start the command", -1);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      return error(trimmed, cwd.toString(), "command interrupted", -1);
    }
    long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("command", trimmed);
    result.put("workingDir", relativize(workspace, cwd));
    result.put("stdout", ran.stdout());
    result.put("stderr", ran.stderr());
    result.put("exitCode", ran.exitCode());
    result.put("durationMs", durationMs);
    result.put("truncated", ran.truncated());
    if (ran.timedOut()) {
      result.put("error", "command timed out");
    } else if (ran.exitCode() != 0) {
      result.put("error", "command exited with " + ran.exitCode());
    }
    return result;
  }

  private Map<String, Object> awaitConfirmation(ToolContext toolContext, Map<String, Object> args) {
    if (!requireConfirmation || confirmations == null) {
      return null;
    }
    String confirmationId = toolContext == null ? "" : toolContext.functionCallId().orElse("");
    if (confirmationId.isEmpty()) {
      confirmationId = taskId + "-terminal";
    }
    confirmations.prepare(taskId, confirmationId);
    if (sink != null) {
      sink.accept(
          Frames.toolApproval(
              new ToolApprovalRecord(
                  confirmationId,
                  confirmationId,
                  NAME,
                  args,
                  hintOf(args),
                  ProtocolConstants.TOOL_APPROVAL_STATUS_PENDING)));
    }
    Optional<Boolean> decision =
        confirmations.awaitDecision(taskId, confirmationId, CONFIRMATION_TIMEOUT);
    if (decision.isEmpty()) {
      emitApproval(confirmationId, args, ProtocolConstants.TOOL_APPROVAL_STATUS_REJECTED);
      return error(stringValue(args.get("command")), "", "tool confirmation timed out", -1);
    }
    if (!decision.get()) {
      emitApproval(confirmationId, args, ProtocolConstants.TOOL_APPROVAL_STATUS_REJECTED);
      return error(stringValue(args.get("command")), "", "This tool call is rejected.", -1);
    }
    emitApproval(confirmationId, args, ProtocolConstants.TOOL_APPROVAL_STATUS_APPROVED);
    return null;
  }

  private void emitApproval(String confirmationId, Map<String, Object> args, String status) {
    if (sink == null) {
      return;
    }
    sink.accept(
        Frames.toolApproval(
            new ToolApprovalRecord(confirmationId, confirmationId, NAME, args, hintOf(args), status)));
  }

  Path resolveWorkingDirectory(String workingDir) {
    if (workspace == null) {
      return null;
    }
    Path root = workspace.toAbsolutePath().normalize();
    String raw = workingDir == null ? "" : workingDir.trim();
    if (raw.isEmpty()) {
      return root;
    }
    Path candidate;
    try {
      Path input = Path.of(raw);
      candidate = (input.isAbsolute() ? input : root.resolve(input)).toAbsolutePath().normalize();
    } catch (RuntimeException error) {
      return null;
    }
    if (!candidate.startsWith(root)) {
      return null;
    }
    return candidate;
  }

  static Duration timeoutOf(Integer timeoutSeconds) {
    if (timeoutSeconds == null || timeoutSeconds <= 0) {
      return DEFAULT_TIMEOUT;
    }
    Duration timeout = Duration.ofSeconds(timeoutSeconds.longValue());
    if (timeout.compareTo(MAX_TIMEOUT) > 0) {
      return MAX_TIMEOUT;
    }
    return timeout;
  }

  static Integer timeoutSecondsOf(Object value) {
    if (value instanceof Number number) {
      return number.intValue();
    }
    if (value instanceof String text && !text.isBlank()) {
      try {
        return Integer.parseInt(text.trim());
      } catch (NumberFormatException ignored) {
        return null;
      }
    }
    return null;
  }

  static CommandResult runProcess(String command, Path cwd, Duration timeout)
      throws IOException, InterruptedException {
    ProcessBuilder builder = new ProcessBuilder(shellCommand(command));
    builder.directory(cwd.toFile());
    builder.redirectErrorStream(false);
    Process process = builder.start();
    ByteArrayOutputStream stdout = new ByteArrayOutputStream();
    ByteArrayOutputStream stderr = new ByteArrayOutputStream();
    Thread stdoutReader = startReader(process.getInputStream(), stdout);
    Thread stderrReader = startReader(process.getErrorStream(), stderr);
    boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
    if (!finished) {
      process.destroyForcibly();
      process.waitFor(2, TimeUnit.SECONDS);
    }
    stdoutReader.join(1000);
    stderrReader.join(1000);
    boolean truncated = stdout.size() >= MAX_OUTPUT_BYTES || stderr.size() >= MAX_OUTPUT_BYTES;
    int exitCode = finished ? process.exitValue() : -1;
    return new CommandResult(
        limit(stdout.toString(StandardCharsets.UTF_8)),
        limit(stderr.toString(StandardCharsets.UTF_8)),
        exitCode,
        !finished,
        truncated);
  }

  private static String[] shellCommand(String command) {
    if (isWindows()) {
      String comspec = System.getenv("COMSPEC");
      String shell = comspec == null || comspec.isBlank() ? "cmd.exe" : comspec;
      return new String[] {shell, "/D", "/S", "/C", command};
    }
    String envShell = System.getenv("SHELL");
    String shell = envShell == null || envShell.isBlank() ? "/bin/zsh" : envShell;
    return new String[] {shell, "-lc", command};
  }

  private static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase().contains("win");
  }

  private static Thread startReader(java.io.InputStream input, ByteArrayOutputStream output) {
    Thread thread =
        new Thread(
            () -> {
              byte[] buffer = new byte[4096];
              try {
                int read;
                while ((read = input.read(buffer)) >= 0) {
                  int remaining = MAX_OUTPUT_BYTES - output.size();
                  if (remaining <= 0) {
                    break;
                  }
                  output.write(buffer, 0, Math.min(read, remaining));
                }
              } catch (IOException ignored) {
                // The process closed the stream.
              }
            },
            "assistant-terminal-reader");
    thread.setDaemon(true);
    thread.start();
    return thread;
  }

  private static String limit(String text) {
    if (text == null) {
      return "";
    }
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    if (bytes.length <= MAX_OUTPUT_BYTES) {
      return text;
    }
    return new String(bytes, 0, MAX_OUTPUT_BYTES, StandardCharsets.UTF_8);
  }

  private static Map<String, Object> argsOf(String command, String workingDir, Integer timeoutSeconds) {
    Map<String, Object> args = new LinkedHashMap<>();
    args.put("command", command == null ? "" : command);
    if (workingDir != null && !workingDir.isBlank()) {
      args.put("workingDir", workingDir);
    }
    if (timeoutSeconds != null) {
      args.put("timeoutSeconds", timeoutSeconds);
    }
    return args;
  }

  private static Map<String, Object> error(String command, String workingDir, String message, int exitCode) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("command", command);
    result.put("workingDir", workingDir);
    result.put("stdout", "");
    result.put("stderr", "");
    result.put("exitCode", exitCode);
    result.put("durationMs", 0);
    result.put("truncated", false);
    result.put("error", message);
    return result;
  }

  private static String hintOf(Map<String, Object> args) {
    return "Allow the assistant to run " + stringValue(args.get("command"));
  }

  private static String stringValue(Object value) {
    return value == null ? "" : String.valueOf(value);
  }

  private static String relativize(Path root, Path file) {
    if (root == null) {
      return file.toString();
    }
    try {
      String relative = root.toAbsolutePath().normalize().relativize(file).toString().replace('\\', '/');
      return relative.isEmpty() ? "." : relative;
    } catch (IllegalArgumentException error) {
      return file.toString();
    }
  }

  @FunctionalInterface
  interface CommandRunner {
    CommandResult run(String command, Path cwd, Duration timeout) throws IOException, InterruptedException;
  }

  record CommandResult(String stdout, String stderr, int exitCode, boolean timedOut, boolean truncated) {}
}
