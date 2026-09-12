package com.antadmin.assistant.runtime.adk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.antadmin.assistant.runtime.openai.OpenAiCompatibleConfig;
import com.antadmin.assistant.runtime.Message;
import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import com.antadmin.assistant.runtime.spi.Authorization;
import com.antadmin.assistant.runtime.tools.WorkspaceToolProvider;
import com.antadmin.assistant.protocol.Frame;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ArrayList;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

class OpenAiChatCompletionsLlmTest {

  @Test
  @Timeout(20)
  void thinkingSurvivesTwoToolRoundsThroughAdk(@TempDir Path workspace) throws Exception {
    Files.writeString(workspace.resolve("sample.txt"), "sample text");
    var requests = new CopyOnWriteArrayList<JsonNode>();
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/chat/completions", exchange -> {
      requests.add(new ObjectMapper().readTree(exchange.getRequestBody()));
      var round = requests.size();
      var body = round <= 2 ? """
          data: {"choices":[{"delta":{"reasoning_content":"Plan %d "}}]}

          data: {"choices":[{"delta":{"reasoning_content":"read."}}]}

          data: {"choices":[{"delta":{"content":"Reading %d"}}]}

          data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"read-%d","function":{"name":"files","arguments":"{\\"action\\":\\"read\\",\\"path\\":\\"sample.txt\\"}"}}]},"finish_reason":"tool_calls"}]}

          data: [DONE]

          """.formatted(round, round, round) : """
          data: {"choices":[{"delta":{"content":"Done"},"finish_reason":"stop"}]}

          data: [DONE]

          """;
      exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
      exchange.sendResponseHeaders(200, 0);
      try (var output = exchange.getResponseBody()) {
        output.write(body.getBytes(StandardCharsets.UTF_8));
      }
    });
    server.start();
    try {
      var runtime = new AdkAssistantRuntime(new OpenAiCompatibleModelResolver(),
          new WorkspaceToolProvider(new ConfirmationRegistry()), request -> "Read the file.", Authorization.permitAll());
      var frames = new ArrayList<Frame>();
      runtime.run(RunRequest.builder().taskId("thinking-tools").model("thinking-model").apiKey("test")
          .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
          .workingDirectory(workspace.toString()).toolAccessMode("full-access")
          .messages(List.of(Message.user("Read sample.txt twice"))).build(), frames::add);
      assertEquals(3, requests.size());
      for (var requestIndex = 1; requestIndex < requests.size(); requestIndex++) {
        var calls = 0;
        var results = 0;
        for (var message : requests.get(requestIndex).path("messages")) {
          if (message.has("tool_calls")) {
            calls++;
            assertEquals("Plan " + calls + " read.", message.path("reasoning_content").asText());
            assertEquals("Reading " + calls, message.path("content").asText());
            assertEquals("read-" + calls, message.at("/tool_calls/0/id").asText());
          }
          if ("tool".equals(message.path("role").asText())) {
            results++;
            assertTrue(message.path("content").asText().contains("sample text"));
          }
        }
        assertEquals(requestIndex, calls);
        assertEquals(requestIndex, results);
      }
      assertEquals("Finish", frames.getLast().control().processControl());
    }
    finally {
      server.stop(0);
    }
  }

  @Test
  void oneThinkingTurnArrivesAsThoughtPartsAndTextParts() throws Exception {
    AtomicReference<String> authorization = new AtomicReference<>();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/chat/completions",
        exchange -> {
          authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
          exchange.getRequestBody().readAllBytes();
          byte[] body = thinkingStream().getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
          exchange.sendResponseHeaders(200, 0);
          try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
          }
        });
    server.start();
    try {
      OpenAiChatCompletionsLlm model =
          new OpenAiChatCompletionsLlm(
              new OpenAiCompatibleConfig(
                  "http://127.0.0.1:" + server.getAddress().getPort(), "secret", "thinking-model", ""),
              HttpClient.newHttpClient());
      LlmRequest request =
          LlmRequest.builder()
              .model("thinking-model")
              .contents(
                  List.of(
                      Content.builder().role("user").parts(Part.fromText("Hello")).build()))
              .build();

      List<LlmResponse> responses = model.generateContent(request, true).toList().blockingGet();

      assertEquals("Bearer secret", authorization.get());
      assertEquals(5, responses.size());
      List<Part> firstThought = partsOf(responses, 0);
      assertEquals("Let me ", firstThought.get(0).text().orElseThrow());
      assertTrue(firstThought.get(0).thought().orElseThrow());
      assertEquals(true, responses.get(0).partial().orElseThrow());
      assertEquals("think", partsOf(responses, 1).get(0).text().orElseThrow());
      assertEquals("Hi", partsOf(responses, 2).get(0).text().orElseThrow());
      List<Part> commitParts = partsOf(responses, 3);
      assertEquals("Let me think", commitParts.get(0).text().orElseThrow());
      assertTrue(commitParts.get(0).thought().orElseThrow());
      assertEquals("Hi", commitParts.get(1).text().orElseThrow());
      assertEquals(
          com.google.genai.types.FinishReason.Known.STOP,
          responses.get(4).finishReason().orElseThrow().knownEnum());
    } finally {
      server.stop(0);
    }
  }

  private static List<Part> partsOf(List<LlmResponse> responses, int index) {
    return responses.get(index).content().orElseThrow().parts().orElseThrow();
  }

  private static String thinkingStream() {
    return "data: {\"model\":\"thinking-model\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"reasoning_content\":\"Let me \"}}]}\n"
        + "\n"
        + "data: {\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"think\"}}]}\n"
        + "\n"
        + "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hi\"}}]}\n"
        + "\n"
        + "data: {\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":5,\"total_tokens\":8}}\n"
        + "\n"
        + "data: [DONE]\n"
        + "\n";
  }
}
