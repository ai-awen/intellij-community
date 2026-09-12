package com.antadmin.assistant.runtime.openai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.antadmin.assistant.protocol.Frame;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.runtime.Message;
import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.spi.Authorization;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OpenAiCompatibleRuntimeTest {

  @Test
  void chatRequestUsesTheRequestModelAndUserMessage() {
    OpenAiCompatibleRuntime runtime =
        new OpenAiCompatibleRuntime(Authorization.permitAll(), HttpClient.newHttpClient());
    Map<String, Object> payload =
        runtime.chatRequest(
            RunRequest.builder()
                .taskId("task-1")
                .apiKey("secret")
                .model("deepseek-v4-flash-0731")
                .baseUrl("https://ai.gitee.com/v1")
                .messages(List.of(Message.user("你好")))
                .build());
    assertEquals("deepseek-v4-flash-0731", payload.get("model"));
    assertEquals(true, payload.get("stream"));
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> messages = (List<Map<String, Object>>) payload.get("messages");
    assertEquals("user", messages.get(0).get("role"));
    assertEquals("你好", messages.get(0).get("content"));
    assertEquals(
        "https://ai.gitee.com/v1/chat/completions",
        OpenAiCompatibleConfig.fromRequest("https://ai.gitee.com/v1", "secret", "m")
            .chatCompletionsUrl());
  }

  @Test
  void extractDeltaReadsTheSseChunk() {
    assertEquals(
        "Hel",
        OpenAiCompatibleRuntime.extractDelta(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}"));
    assertEquals("", OpenAiCompatibleRuntime.extractDelta("data: [DONE]"));
  }

  @Test
  void missingRequestHeadersKeepTheRuntimeFromCallingTheModel() {
    List<Frame> frames = new ArrayList<>();
    OpenAiCompatibleRuntime runtime = new OpenAiCompatibleRuntime(Authorization.permitAll());
    runtime.run(
        RunRequest.builder().taskId("task-1").messages(List.of(Message.user("hi"))).build(),
        frames::add);
    assertTrue(
        frames.stream()
            .anyMatch(
                frame ->
                    frame.error() != null
                        && ProtocolConstants.ERROR_CODE_ASSISTANT_UPSTREAM.equals(frame.error().code())
                        && frame.error().message().contains("request header")));
  }
}
