package com.antadmin.assistant.runtime.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.adk.WorkspacePromptProvider;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TerminalToolTest {

  @TempDir Path workspace;

  @Test
  void executeRunsTheCommandInTheWorkspace() {
    TerminalTool tool =
        new TerminalTool(
            workspace,
            new ConfirmationRegistry(),
            "task-1",
            false,
            frame -> {},
            (command, cwd, timeout) ->
                new TerminalTool.CommandResult("ok\n", "", 0, false, false));
    Map<String, Object> result = tool.execute("echo ok", "", 15);
    assertEquals("echo ok", result.get("command"));
    assertEquals("ok\n", result.get("stdout"));
    assertEquals(0, result.get("exitCode"));
    assertEquals(".", result.get("workingDir"));
  }

  @Test
  void emptyCommandIsRejected() {
    Map<String, Object> result = tool().execute("  ", "", null);
    assertEquals("command is required", result.get("error"));
    assertEquals(-1, result.get("exitCode"));
  }

  @Test
  void workingDirectoryOutsideTheWorkspaceIsRejected() {
    Map<String, Object> result = tool().execute("echo ok", "../secret", null);
    assertEquals("working directory is outside the workspace", result.get("error"));
  }

  @Test
  void missingWorkspaceIsRejected() {
    TerminalTool tool =
        new TerminalTool(null, new ConfirmationRegistry(), "task-1", false, frame -> {});
    Map<String, Object> result = tool.execute("echo ok", "", null);
    assertEquals("workspace root is missing", result.get("error"));
  }

  @Test
  void timeoutUsesTheDefaultAndTheCap() {
    assertEquals(Duration.ofSeconds(15), TerminalTool.timeoutOf(null));
    assertEquals(Duration.ofSeconds(15), TerminalTool.timeoutOf(0));
    assertEquals(Duration.ofSeconds(30), TerminalTool.timeoutOf(30));
    assertEquals(Duration.ofSeconds(120), TerminalTool.timeoutOf(999));
    assertEquals(30, TerminalTool.timeoutSecondsOf(30.0));
  }

  @Test
  void executeRunsARealLocalCommand() {
    Map<String, Object> result = tool().execute("echo ok", "", 15);
    assertEquals(0, result.get("exitCode"));
    assertTrue(String.valueOf(result.get("stdout")).contains("ok"));
  }

  @Test
  void confirmationRejectsTheCall() throws Exception {
    ConfirmationRegistry registry = new ConfirmationRegistry();
    TerminalTool terminal =
        new TerminalTool(
            workspace,
            registry,
            "task-1",
            true,
            frame -> {},
            (command, cwd, timeout) -> {
              throw new AssertionError("the command must not run");
            });
    var executor = Executors.newSingleThreadExecutor();
    try {
      Future<Map<String, Object>> future =
          executor.submit(() -> terminal.terminal_exec("echo ok", "", 15, null));
      boolean submitted = false;
      for (int attempt = 0; attempt < 200; attempt++) {
        if (registry.submit("task-1", "task-1-terminal", false)) {
          submitted = true;
          break;
        }
        Thread.sleep(10);
      }
      assertTrue(submitted);
      Map<String, Object> result = future.get(5, TimeUnit.SECONDS);
      assertEquals("This tool call is rejected.", result.get("error"));
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void instructionIncludesTheTerminalTool() {
    String instruction =
        new WorkspacePromptProvider()
            .instruction(RunRequest.builder().workingDirectory("/work/project").build());
    assertTrue(instruction.contains("terminal_exec"));
    assertTrue(instruction.contains("Workspace root: /work/project"));
  }

  private TerminalTool tool() {
    return new TerminalTool(workspace, new ConfirmationRegistry(), "task-1", false, frame -> {});
  }
}
