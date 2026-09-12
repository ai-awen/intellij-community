package com.antadmin.assistant.runtime.tools;

import com.antadmin.assistant.protocol.Frames;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.protocol.ToolApprovalRecord;
import com.antadmin.assistant.runtime.Sink;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import com.google.adk.tools.Annotations;
import com.google.adk.tools.ToolContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Workspace file tool named {@code files}. It reads a file, or it replaces the whole file. An empty
 * edit deletes the file. An edit of a missing file creates it.
 */
public final class FilesTool {

  public static final String NAME = "files";
  public static final String ACTION_READ = "read";
  public static final String ACTION_EDIT = "edit";
  public static final String RESULT_READ = "read";
  public static final String RESULT_CREATE = "create";
  public static final String RESULT_EDIT = "edit";
  public static final String RESULT_DELETE = "delete";
  public static final String TOOL_ACCESS_FULL = "full-access";
  static final Duration CONFIRMATION_TIMEOUT = Duration.ofMinutes(10);

  private final Path workspace;
  private final ConfirmationRegistry confirmations;
  private final String taskId;
  private final boolean requireConfirmation;
  private final Sink sink;

  public FilesTool(
      Path workspace,
      ConfirmationRegistry confirmations,
      String taskId,
      boolean requireConfirmation,
      Sink sink) {
    this.workspace = workspace;
    this.confirmations = confirmations;
    this.taskId = taskId == null ? "" : taskId;
    this.requireConfirmation = requireConfirmation;
    this.sink = sink;
  }

  /**
   * Reads or edits one file in the workspace.
   *
   * @param action {@code read} or {@code edit}
   * @param path file path, relative to the workspace root unless it is absolute
   * @param content new file text for {@code edit}. Empty content deletes the file. Omit it for read.
   */
  public Map<String, Object> files(
      @Annotations.Schema(
              name = "action",
              description =
                  "read to load a file. edit to replace the whole file, create a missing file, or delete a file with empty content.")
          String action,
      @Annotations.Schema(
              name = "path",
              description = "File path. Relative paths use the workspace root.")
          String path,
      @Annotations.Schema(
              name = "content",
              description = "New file text for edit. Empty content deletes the file. Omit for read.",
              optional = true)
          String content,
      @Annotations.Schema(name = "toolContext", description = "ADK tool context", optional = true)
          ToolContext toolContext) {
    Map<String, Object> args = argsOf(action, path, content);
    Map<String, Object> rejected = awaitConfirmation(toolContext, args);
    if (rejected != null) {
      return rejected;
    }
    return execute(action, path, content);
  }

  Map<String, Object> execute(String action, String path, String content) {
    String normalizedAction = action == null ? "" : action.trim();
    if (ACTION_READ.equalsIgnoreCase(normalizedAction)) {
      return read(path);
    }
    if (ACTION_EDIT.equalsIgnoreCase(normalizedAction)) {
      return edit(path, content == null ? "" : content);
    }
    return error(path, "", "action must be read or edit");
  }

  private Map<String, Object> read(String path) {
    ResolvedFile resolved = resolve(path);
    if (resolved.error() != null) {
      return error(path, resolved.resolvedPath(), resolved.error());
    }
    if (!Files.isRegularFile(resolved.file())) {
      return error(path, resolved.resolvedPath(), "file does not exist");
    }
    String text;
    try {
      text = Files.readString(resolved.file(), StandardCharsets.UTF_8);
    } catch (IOException error) {
      return error(path, resolved.resolvedPath(), "cannot read the file");
    }
    Map<String, Object> result = baseResult(path, resolved.resolvedPath(), RESULT_READ);
    result.put("content", text);
    result.put("addedLines", 0);
    result.put("removedLines", 0);
    result.put("changed", false);
    return result;
  }

  private Map<String, Object> edit(String path, String content) {
    ResolvedFile resolved = resolve(path);
    if (resolved.error() != null) {
      return error(path, resolved.resolvedPath(), resolved.error());
    }
    boolean exists = Files.isRegularFile(resolved.file());
    String previous = "";
    if (exists) {
      try {
        previous = Files.readString(resolved.file(), StandardCharsets.UTF_8);
      } catch (IOException error) {
        return error(path, resolved.resolvedPath(), "cannot read the file");
      }
    }
    if (content.isEmpty()) {
      return delete(path, resolved, exists, previous);
    }
    try {
      Path parent = resolved.file().getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      Files.writeString(resolved.file(), content, StandardCharsets.UTF_8);
    } catch (IOException error) {
      return error(path, resolved.resolvedPath(), "cannot write the file");
    }
    String resultAction = exists ? RESULT_EDIT : RESULT_CREATE;
    LineCount count = lineCount(previous, content);
    Map<String, Object> result = baseResult(path, resolved.resolvedPath(), resultAction);
    result.put("addedLines", count.added());
    result.put("removedLines", count.removed());
    result.put("changed", !previous.equals(content));
    return result;
  }

  private Map<String, Object> delete(
      String path, ResolvedFile resolved, boolean exists, String previous) {
    if (exists) {
      try {
        Files.delete(resolved.file());
      } catch (IOException error) {
        return error(path, resolved.resolvedPath(), "cannot delete the file");
      }
    }
    LineCount count = lineCount(previous, "");
    Map<String, Object> result = baseResult(path, resolved.resolvedPath(), RESULT_DELETE);
    result.put("addedLines", count.added());
    result.put("removedLines", count.removed());
    result.put("changed", exists);
    if (!exists) {
      result.put("error", "file does not exist");
    }
    return result;
  }

  private Map<String, Object> awaitConfirmation(ToolContext toolContext, Map<String, Object> args) {
    if (!requireConfirmation || confirmations == null) {
      return null;
    }
    String confirmationId =
        toolContext == null ? "" : toolContext.functionCallId().orElse("");
    if (confirmationId.isEmpty()) {
      confirmationId = taskId + "-files";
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
      return error(stringValue(args.get("path")), "", "tool confirmation timed out");
    }
    if (!decision.get()) {
      emitApproval(confirmationId, args, ProtocolConstants.TOOL_APPROVAL_STATUS_REJECTED);
      return error(stringValue(args.get("path")), "", "This tool call is rejected.");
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

  private ResolvedFile resolve(String path) {
    if (workspace == null) {
      return new ResolvedFile(null, "", "workspace root is missing");
    }
    String raw = path == null ? "" : path.trim();
    if (raw.isEmpty()) {
      return new ResolvedFile(null, "", "path is required");
    }
    Path root;
    Path candidate;
    try {
      root = workspace.toAbsolutePath().normalize();
      Path input = Path.of(raw);
      candidate = (input.isAbsolute() ? input : root.resolve(input)).toAbsolutePath().normalize();
    } catch (RuntimeException error) {
      return new ResolvedFile(null, raw, "path is invalid");
    }
    if (!candidate.startsWith(root)) {
      return new ResolvedFile(candidate, candidate.toString(), "path is outside the workspace");
    }
    return new ResolvedFile(candidate, relativize(root, candidate), null);
  }

  static Path resolveWorkspace(String workingDirectory) {
    String raw = workingDirectory == null ? "" : workingDirectory.trim();
    if (raw.isEmpty()) {
      return null;
    }
    return Path.of(raw).toAbsolutePath().normalize();
  }

  static boolean isFullAccess(String toolAccessMode) {
    return TOOL_ACCESS_FULL.equalsIgnoreCase(toolAccessMode == null ? "" : toolAccessMode.trim());
  }

  static LineCount lineCount(String previous, String next) {
    if (previous.equals(next)) {
      return new LineCount(0, 0);
    }
    return new LineCount(countLines(next), countLines(previous));
  }

  static int countLines(String text) {
    if (text == null || text.isEmpty()) {
      return 0;
    }
    int count = 1;
    for (int index = 0; index < text.length(); index++) {
      if (text.charAt(index) == '\n') {
        count++;
      }
    }
    if (text.endsWith("\n") && count > 0) {
      count--;
    }
    return count;
  }

  private static Map<String, Object> argsOf(String action, String path, String content) {
    Map<String, Object> args = new LinkedHashMap<>();
    args.put("action", action == null ? "" : action);
    args.put("path", path == null ? "" : path);
    if (content != null) {
      args.put("content", content);
    }
    return args;
  }

  private static Map<String, Object> baseResult(String path, String resolvedPath, String action) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("path", path == null ? "" : path);
    result.put("resolvedPath", resolvedPath == null ? "" : resolvedPath);
    result.put("action", action);
    return result;
  }

  private static Map<String, Object> error(String path, String resolvedPath, String message) {
    Map<String, Object> result = baseResult(path, resolvedPath, "");
    result.put("addedLines", 0);
    result.put("removedLines", 0);
    result.put("changed", false);
    result.put("error", message);
    return result;
  }

  private static String hintOf(Map<String, Object> args) {
    String action = stringValue(args.get("action"));
    String path = stringValue(args.get("path"));
    if (ACTION_READ.equalsIgnoreCase(action)) {
      return "Allow the assistant to read " + path;
    }
    return "Allow the assistant to edit " + path;
  }

  private static String stringValue(Object value) {
    return value == null ? "" : String.valueOf(value);
  }

  private static String relativize(Path root, Path file) {
    try {
      return root.relativize(file).toString().replace('\\', '/');
    } catch (IllegalArgumentException error) {
      return file.toString();
    }
  }

  private record ResolvedFile(Path file, String resolvedPath, String error) {}

  record LineCount(int added, int removed) {}
}
