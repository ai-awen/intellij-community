package com.antadmin.assistant.runtime.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.chat.ChatCompletionsRequest;
import com.google.adk.tools.BaseTool;
import com.google.adk.tools.FunctionTool;
import com.google.genai.types.FunctionDeclaration;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.Schema;
import com.google.genai.types.Tool;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceToolProviderTest {

  @TempDir Path workspace;

  @Test
  void provideLoadsFilesAndTerminalIntoTheLlmRequest() throws Exception {
    WorkspaceToolProvider provider = new WorkspaceToolProvider(new ConfirmationRegistry());
    List<BaseTool> tools =
        provider.provide(
            RunRequest.builder()
                .taskId("task-1")
                .workingDirectory(workspace.toString())
                .toolAccessMode("default")
                .build());
    assertEquals(List.of("files", "terminal_exec"), namesOf(tools));

    FunctionTool files = (FunctionTool) tools.get(0);
    FunctionTool terminal = (FunctionTool) tools.get(1);
    FunctionDeclaration filesDeclaration = files.declaration().orElseThrow();
    FunctionDeclaration terminalDeclaration = terminal.declaration().orElseThrow();
    assertEquals("files", filesDeclaration.name().orElse(""));
    assertEquals("terminal_exec", terminalDeclaration.name().orElse(""));
    assertTrue(requiredOf(filesDeclaration).containsAll(Set.of("action", "path")));
    assertTrue(requiredOf(terminalDeclaration).contains("command"));
    assertTrue(!requiredOf(filesDeclaration).contains("toolContext"));
    assertTrue(!requiredOf(terminalDeclaration).contains("toolContext"));

    LlmRequest llmRequest =
        LlmRequest.builder()
            .model("test-model")
            .appendTools(tools)
            .config(
                GenerateContentConfig.builder()
                    .tools(
                        List.of(
                            Tool.builder()
                                .functionDeclarations(
                                    List.of(filesDeclaration, terminalDeclaration))
                                .build()))
                    .build())
            .build();
    assertEquals(Set.of("files", "terminal_exec"), llmRequest.tools().keySet());

    ChatCompletionsRequest chatRequest = ChatCompletionsRequest.fromLlmRequest(llmRequest, false);
    JsonNode root = new ObjectMapper().valueToTree(chatRequest);
    List<String> chatToolNames = new ArrayList<>();
    for (JsonNode tool : root.path("tools")) {
      chatToolNames.add(tool.path("function").path("name").asText());
    }
    assertEquals(List.of("files", "terminal_exec"), chatToolNames);
    assertEquals("function", root.path("tools").path(0).path("type").asText());
    assertEquals("function", root.path("tools").path(1).path("type").asText());
  }

  private static List<String> namesOf(List<BaseTool> tools) {
    return tools.stream().map(BaseTool::name).toList();
  }

  private static Set<String> requiredOf(FunctionDeclaration declaration) {
    Schema schema = declaration.parameters().orElseThrow();
    return Set.copyOf(schema.required().orElse(List.of()));
  }
}
