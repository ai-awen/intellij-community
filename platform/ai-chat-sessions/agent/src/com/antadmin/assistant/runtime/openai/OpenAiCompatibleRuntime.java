package com.antadmin.assistant.runtime.openai;

import com.antadmin.assistant.protocol.Frames;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.runtime.AssistantRuntime;
import com.antadmin.assistant.runtime.Message;
import com.antadmin.assistant.runtime.MessagePart;
import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.Sink;
import com.antadmin.assistant.runtime.spi.Authorization;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Calls an OpenAI-compatible {@code /chat/completions} endpoint and emits protocol markdown frames.
 * The api key, the model and the base URL come from the request headers.
 */
public final class OpenAiCompatibleRuntime implements AssistantRuntime {

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final String ITEM_ID_PREFIX = "assistant-markdown-";

  private final Authorization authorization;
  private final HttpClient httpClient;

  public OpenAiCompatibleRuntime(Authorization authorization) {
    this(authorization, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build());
  }

  OpenAiCompatibleRuntime(Authorization authorization, HttpClient httpClient) {
    this.authorization = authorization == null ? request -> {} : authorization;
    this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
  }

  @Override
  public void run(RunRequest request, Sink sink) {
    authorization.authorize(request);
    sink.accept(Frames.renderAgent());
    sink.accept(Frames.control(ProtocolConstants.PROCESS_START));
    String itemId = ITEM_ID_PREFIX + request.taskId();
    try {
      complete(request, itemId, sink);
      sink.accept(Frames.markdown(itemId, ProtocolConstants.CONTENT_STATUS_FINISH, ""));
      sink.accept(Frames.finish());
    } catch (RuntimeException error) {
      String message =
          error.getMessage() == null ? ProtocolConstants.ERROR_MESSAGE_DEFAULT : error.getMessage();
      sink.acceptAll(
          Frames.errorAndFinish(ProtocolConstants.ERROR_CODE_ASSISTANT_UPSTREAM, message, ""));
    }
  }

  private void complete(RunRequest request, String itemId, Sink sink) {
    OpenAiCompatibleConfig resolved =
        OpenAiCompatibleConfig.fromRequest(request.baseUrl(), request.apiKey(), request.model());
    if (!resolved.configured()) {
      throw new IllegalStateException("missing model api key, model or base url in the request header");
    }
    try {
      String body = MAPPER.writeValueAsString(chatRequest(request, resolved));
      HttpRequest httpRequest =
          HttpRequest.newBuilder(URI.create(resolved.chatCompletionsUrl()))
              .timeout(Duration.ofSeconds(120))
              .header("Authorization", "Bearer " + resolved.apiKey())
              .header("Content-Type", "application/json")
              .header("Accept", "text/event-stream")
              .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
              .build();
      HttpResponse<InputStream> response =
          httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
      if (response.statusCode() < 200 || response.statusCode() >= 300) {
        String errorBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
        throw new IllegalStateException(
            "model HTTP " + response.statusCode() + ": " + trimBody(errorBody));
      }
      try (BufferedReader reader =
          new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
        String line;
        while ((line = reader.readLine()) != null) {
          String delta = extractDelta(line);
          if (delta == null || delta.isEmpty()) {
            continue;
          }
          sink.accept(Frames.markdown(itemId, ProtocolConstants.CONTENT_STATUS_RUNNING, delta));
        }
      }
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("model request interrupted", error);
    } catch (Exception error) {
      if (error instanceof IllegalStateException illegal) {
        throw illegal;
      }
      throw new IllegalStateException(error.getMessage(), error);
    }
  }

  Map<String, Object> chatRequest(RunRequest request) {
    return chatRequest(
        request, OpenAiCompatibleConfig.fromRequest(request.baseUrl(), request.apiKey(), request.model()));
  }

  private Map<String, Object> chatRequest(RunRequest request, OpenAiCompatibleConfig resolved) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("model", resolved.model());
    payload.put("messages", messages(request));
    payload.put("stream", true);
    if (request.temperature() != null) {
      payload.put("temperature", request.temperature());
    }
    if (request.maxTokens() != null && request.maxTokens() > 0) {
      payload.put("max_tokens", request.maxTokens());
    }
    return payload;
  }

  static List<Map<String, Object>> messages(RunRequest request) {
    List<Map<String, Object>> messages = new ArrayList<>();
    for (Message message : request.messagesOrEmpty()) {
      String role = roleOf(message.role());
      String content = textOf(message);
      if (role.isEmpty() || content.isEmpty()) {
        continue;
      }
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("role", role);
      item.put("content", content);
      messages.add(item);
    }
    if (messages.isEmpty()) {
      messages.add(Map.of("role", "user", "content", ""));
    }
    return messages;
  }

  static String extractDelta(String line) {
    if (line == null) {
      return "";
    }
    String trimmed = line.trim();
    if (trimmed.isEmpty() || trimmed.startsWith(":")) {
      return "";
    }
    if (trimmed.startsWith("data:")) {
      trimmed = trimmed.substring(5).trim();
    }
    if (trimmed.isEmpty() || "[DONE]".equals(trimmed)) {
      return "";
    }
    try {
      JsonNode root = MAPPER.readTree(trimmed);
      JsonNode delta = root.path("choices").path(0).path("delta").path("content");
      if (delta.isTextual()) {
        return delta.asText();
      }
      JsonNode content = root.path("choices").path(0).path("message").path("content");
      if (content.isTextual()) {
        return content.asText();
      }
      return "";
    } catch (Exception error) {
      return "";
    }
  }

  private static String roleOf(String role) {
    if (Message.ROLE_SYSTEM.equals(role)
        || Message.ROLE_USER.equals(role)
        || Message.ROLE_ASSISTANT.equals(role)) {
      return role;
    }
    return "";
  }

  private static String textOf(Message message) {
    StringBuilder builder = new StringBuilder();
    for (MessagePart part : message.partsOrEmpty()) {
      if (MessagePart.TYPE_TEXT.equals(part.type()) && part.value() != null && !part.value().isBlank()) {
        if (!builder.isEmpty()) {
          builder.append('\n');
        }
        builder.append(part.value().trim());
      }
    }
    if (!builder.isEmpty()) {
      return builder.toString();
    }
    return message.content() == null ? "" : message.content().trim();
  }

  private static String trimBody(String body) {
    if (body == null) {
      return "";
    }
    String trimmed = body.trim();
    return trimmed.length() > 300 ? trimmed.substring(0, 300) : trimmed;
  }
}
