package com.antadmin.assistant.runtime.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.adk.WorkspacePromptProvider;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FilesToolTest {

  @TempDir Path workspace;

  @Test
  void readReturnsTheFileText() throws Exception {
    Files.writeString(workspace.resolve("notes.txt"), "hello\nworld\n");
    Map<String, Object> result = tool().execute("read", "notes.txt", null);
    assertEquals("read", result.get("action"));
    assertEquals("hello\nworld\n", result.get("content"));
    assertEquals("notes.txt", result.get("resolvedPath"));
    assertFalse((Boolean) result.get("changed"));
  }

  @Test
  void editCreatesAMissingFile() throws Exception {
    Map<String, Object> result = tool().execute("edit", "src/App.kt", "fun main() {}\n");
    assertEquals("create", result.get("action"));
    assertEquals(1, result.get("addedLines"));
    assertEquals(0, result.get("removedLines"));
    assertTrue((Boolean) result.get("changed"));
    assertEquals("fun main() {}\n", Files.readString(workspace.resolve("src/App.kt")));
  }

  @Test
  void editReplacesTheWholeFile() throws Exception {
    Files.writeString(workspace.resolve("a.txt"), "one\ntwo\n");
    Map<String, Object> result = tool().execute("edit", "a.txt", "one\nthree\nfour\n");
    assertEquals("edit", result.get("action"));
    assertEquals(3, result.get("addedLines"));
    assertEquals(2, result.get("removedLines"));
    assertEquals("one\nthree\nfour\n", Files.readString(workspace.resolve("a.txt")));
  }

  @Test
  void emptyEditDeletesTheFile() throws Exception {
    Files.writeString(workspace.resolve("gone.txt"), "line\n");
    Map<String, Object> result = tool().execute("edit", "gone.txt", "");
    assertEquals("delete", result.get("action"));
    assertEquals(0, result.get("addedLines"));
    assertEquals(1, result.get("removedLines"));
    assertTrue((Boolean) result.get("changed"));
    assertFalse(Files.exists(workspace.resolve("gone.txt")));
  }

  @Test
  void pathOutsideTheWorkspaceIsRejected() {
    Map<String, Object> result = tool().execute("read", "../secret.txt", null);
    assertEquals("path is outside the workspace", result.get("error"));
  }

  @Test
  void unknownActionIsRejected() {
    Map<String, Object> result = tool().execute("grep", "a.txt", null);
    assertEquals("action must be read or edit", result.get("error"));
  }

  @Test
  void confirmationRejectsTheCall() throws Exception {
    ConfirmationRegistry registry = new ConfirmationRegistry();
    FilesTool files = new FilesTool(workspace, registry, "task-1", true, frame -> {});
    var executor = Executors.newSingleThreadExecutor();
    try {
      Future<Map<String, Object>> future =
          executor.submit(() -> files.files("read", "notes.txt", null, null));
      boolean submitted = false;
      for (int attempt = 0; attempt < 200; attempt++) {
        if (registry.submit("task-1", "task-1-files", false)) {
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
  void instructionIncludesTheWorkspaceRoot() {
    String instruction =
        new WorkspacePromptProvider()
            .instruction(RunRequest.builder().workingDirectory("/work/project").build());
    assertTrue(instruction.contains("Workspace root: /work/project"));
    assertTrue(instruction.contains("files"));
  }

  @Test
  void lineCountIgnoresAnUnchangedFile() {
    FilesTool.LineCount count = FilesTool.lineCount("a\nb\n", "a\nb\n");
    assertEquals(0, count.added());
    assertEquals(0, count.removed());
  }

  private FilesTool tool() {
    return new FilesTool(workspace, new ConfirmationRegistry(), "task-1", false, frame -> {});
  }
}
