package com.antadmin.assistant.runtime.adk;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.adk.JsonBaseModel;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import com.google.genai.types.Content;
import com.google.genai.types.FinishReason;
import com.google.genai.types.FunctionCall;
import com.google.genai.types.FunctionDeclaration;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponseUsageMetadata;
import com.google.genai.types.Part;
import com.google.genai.types.Tool;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * Wire mapping of one OpenAI-compatible chat completions model.
 *
 * <p>The ADK chat completions driver reads only {@code delta.content}, so the reasoning text of a
 * thinking model never becomes a thought part. This codec keeps the same request and response
 * shape, and it maps {@code delta.reasoning_content} to a thought part.
 */
final class OpenAiChatCompletionsCodec {

  /** The ADK mapper handles the optional fields of a genai {@code Schema}. */
  private static final ObjectMapper MAPPER = JsonBaseModel.getMapper();
  private static final String ROLE_MODEL = "model";
  private static final String EMPTY_JSON_OBJECT = "{}";

  private OpenAiChatCompletionsCodec() {}

  /** Returns the JSON body of one chat completions request. */
  static String requestBody(LlmRequest llmRequest, boolean stream) {
    try {
      return MAPPER.writeValueAsString(requestMap(llmRequest, stream));
    } catch (JsonProcessingException error) {
      throw new IllegalStateException("cannot encode the chat completions request", error);
    }
  }

  static Map<String, Object> requestMap(LlmRequest llmRequest, boolean stream) {
    Map<String, Object> root = new LinkedHashMap<>();
    root.put("model", llmRequest.model().orElse(""));
    root.put("stream", stream);
    if (stream) {
      root.put("stream_options", Map.of("include_usage", true));
    }

    List<Map<String, Object>> messages = new ArrayList<>();
    llmRequest
        .config()
        .flatMap(GenerateContentConfig::systemInstruction)
        .ifPresent(instruction -> messages.add(message("system", instruction.text())));
    for (Content content : llmRequest.contents()) {
      messages.addAll(messagesOf(content));
    }
    if (messages.isEmpty()) {
      messages.add(message("user", ""));
    }
    root.put("messages", messages);

    llmRequest
        .config()
        .ifPresent(
            config -> {
              config.temperature().ifPresent(value -> root.put("temperature", value.doubleValue()));
              config.topP().ifPresent(value -> root.put("top_p", value.doubleValue()));
              config
                  .maxOutputTokens()
                  .ifPresent(value -> root.put("max_tokens", Math.toIntExact(value)));
              config
                  .stopSequences()
                  .filter(values -> !values.isEmpty())
                  .ifPresent(values -> root.put("stop", List.copyOf(values)));
              List<Map<String, Object>> tools = toolDeclarations(config);
              if (!tools.isEmpty()) {
                root.put("tools", tools);
              }
            });

    return root;
  }

  /** Returns the messages of one model history item. A tool result becomes its own tool message. */
  private static List<Map<String, Object>> messagesOf(Content content) {
    List<Map<String, Object>> toolResults = new ArrayList<>();
    List<Map<String, Object>> toolCalls = new ArrayList<>();
    List<String> texts = new ArrayList<>();
    var reasoning = new StringBuilder();
    for (Part part : content.parts().orElse(List.of())) {
      if (part.text().isPresent()) {
        if (part.thought().orElse(false)) {
          reasoning.append(part.text().get());
        }
        else {
          texts.add(part.text().get());
        }
      } else if (part.functionCall().isPresent()) {
        toolCalls.add(toolCallOf(part.functionCall().get()));
      } else if (part.functionResponse().isPresent()) {
        toolResults.add(toolResultOf(part.functionResponse().get()));
      }
    }
    if (!toolResults.isEmpty()) {
      return toolResults;
    }

    Map<String, Object> message = new LinkedHashMap<>();
    String role = content.role().orElse("user");
    message.put("role", ROLE_MODEL.equals(role) ? "assistant" : role);
    if (!texts.isEmpty()) {
      message.put("content", String.join("\n", texts));
    }
    if (!reasoning.isEmpty() && "assistant".equals(message.get("role"))) {
      message.put("reasoning_content", reasoning.toString());
    }
    if (!toolCalls.isEmpty()) {
      message.put("tool_calls", toolCalls);
    }
    if (texts.isEmpty() && reasoning.isEmpty() && toolCalls.isEmpty()) {
      return List.of();
    }
    return List.of(message);
  }

  private static Map<String, Object> message(String role, String text) {
    Map<String, Object> message = new LinkedHashMap<>();
    message.put("role", role);
    message.put("content", text == null ? "" : text);
    return message;
  }

  private static Map<String, Object> toolCallOf(FunctionCall call) {
    Map<String, Object> function = new LinkedHashMap<>();
    function.put("name", call.name().orElse(""));
    function.put("arguments", argumentsJson(call.args().orElse(null)));

    Map<String, Object> toolCall = new LinkedHashMap<>();
    toolCall.put("id", call.id().orElse("call_" + call.name().orElse("unknown")));
    toolCall.put("type", "function");
    toolCall.put("function", function);
    return toolCall;
  }

  private static Map<String, Object> toolResultOf(
      com.google.genai.types.FunctionResponse response) {
    Map<String, Object> message = new LinkedHashMap<>();
    message.put("role", "tool");
    message.put("tool_call_id", response.id().orElse(""));
    message.put("content", argumentsJson(response.response().orElse(null)));
    return message;
  }

  private static String argumentsJson(@Nullable Map<String, Object> arguments) {
    if (arguments == null || arguments.isEmpty()) {
      return EMPTY_JSON_OBJECT;
    }
    try {
      return MAPPER.writeValueAsString(arguments);
    } catch (JsonProcessingException error) {
      return EMPTY_JSON_OBJECT;
    }
  }

  private static List<Map<String, Object>> toolDeclarations(GenerateContentConfig config) {
    List<Map<String, Object>> tools = new ArrayList<>();
    for (Tool tool : config.tools().orElse(List.of())) {
      for (FunctionDeclaration declaration : tool.functionDeclarations().orElse(List.of())) {
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", declaration.name().orElse(""));
        function.put("description", declaration.description().orElse(""));
        function.put(
            "parameters",
            declaration
                .parameters()
                .map(OpenAiChatCompletionsCodec::schemaMap)
                .orElseGet(() -> Map.of("type", "object", "properties", Map.of())));
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("type", "function");
        entry.put("function", function);
        tools.add(entry);
      }
    }
    return tools;
  }

  private static Map<String, Object> schemaMap(Object schema) {
    JsonNode node = MAPPER.valueToTree(schema);
    normalizeSchemaTypes(node);
    return MAPPER.convertValue(node, new TypeReference<Map<String, Object>>() {});
  }

  /** Converts Gemini schema types to JSON Schema types without changing literal values. */
  private static void normalizeSchemaTypes(JsonNode schema) {
    if (!(schema instanceof ObjectNode object)) return;
    var type = object.get("type");
    if (type != null && type.isTextual()) {
      object.put("type", type.asText().toLowerCase(Locale.ROOT));
    }
    for (var property : object.path("properties")) {
      normalizeSchemaTypes(property);
    }
    normalizeSchemaTypes(object.path("items"));
    for (var alternative : object.path("anyOf")) {
      normalizeSchemaTypes(alternative);
    }
  }

  /** Collects the stream of one response and returns one {@link LlmResponse} per protocol event. */
  static final class Stream {
    private final StringBuilder thinking = new StringBuilder();
    private final StringBuilder content = new StringBuilder();
    private final Map<Integer, ToolCallState> toolCalls = new TreeMap<>();
    private String role = ROLE_MODEL;
    private String model = "";
    private @Nullable GenerateContentResponseUsageMetadata usage;

    /** Accepts one server-sent event line and returns every response of that line. */
    List<LlmResponse> acceptLine(@Nullable String line) {
      String trimmed = line == null ? "" : line.trim();
      if (trimmed.isEmpty() || trimmed.startsWith(":")) {
        return List.of();
      }
      if (trimmed.startsWith("data:")) {
        trimmed = trimmed.substring("data:".length()).trim();
      }
      if (trimmed.isEmpty() || "[DONE]".equals(trimmed)) {
        return List.of();
      }
      try {
        return acceptChunk(MAPPER.readTree(trimmed));
      } catch (JsonProcessingException error) {
        throw new IllegalStateException("cannot decode one chat completions chunk", error);
      }
    }

    /** Accepts one complete non-streaming response body and returns every response of it. */
    List<LlmResponse> acceptBody(String body) {
      JsonNode root;
      try {
        root = MAPPER.readTree(body);
      } catch (JsonProcessingException error) {
        throw new IllegalStateException("cannot decode the chat completions response", error);
      }
      List<LlmResponse> responses = new ArrayList<>();
      JsonNode choice = root.path("choices").path(0);
      if (choice.isMissingNode()) {
        return responses;
      }
      updateState(root);
      appendMessage(choice.path("message"));
      if (toolCalls.isEmpty()) responses.add(aggregated());
      responses.add(finalResponse(choice.path("finish_reason").asText("")));
      return responses;
    }

    private List<LlmResponse> acceptChunk(JsonNode root) {
      List<LlmResponse> responses = new ArrayList<>();
      updateState(root);
      JsonNode choices = root.path("choices");
      if (!choices.isArray() || choices.isEmpty()) {
        if (usage != null) {
          responses.add(LlmResponse.builder().partial(true).usageMetadata(usage).build());
        }
        return responses;
      }
      JsonNode choice = choices.get(0);
      JsonNode delta = choice.path("delta");
      List<Part> parts = new ArrayList<>();
      if (!delta.isMissingNode()) {
        updateRole(delta.path("role").asText(""));
        appendThinking(reasoningText(delta), parts);
        appendContent(delta.path("content").asText(""), parts);
        accumulateToolCalls(delta.path("tool_calls"));
      }
      if (!parts.isEmpty()) {
        responses.add(partial(parts));
      }

      String finishReason = choice.path("finish_reason").asText("");
      if (!finishReason.isEmpty()) {
        if (toolCalls.isEmpty() && (thinking.length() > 0 || content.length() > 0)) {
          responses.add(aggregated());
        }
        responses.add(finalResponse(finishReason));
      }
      return responses;
    }

    private void appendMessage(JsonNode message) {
      if (message.isMissingNode()) {
        return;
      }
      updateRole(message.path("role").asText(""));
      String reasoning = reasoningText(message);
      if (!reasoning.isEmpty()) {
        thinking.append(reasoning);
      }
      String text = message.path("content").asText("");
      if (!text.isEmpty()) {
        content.append(text);
      }
      accumulateToolCalls(message.path("tool_calls"));
    }

    private void updateState(JsonNode root) {
      String modelName = root.path("model").asText("");
      if (!modelName.isEmpty()) {
        model = modelName;
      }
      JsonNode usageNode = root.path("usage");
      if (!usageNode.isMissingNode() && !usageNode.isNull()) {
        usage = usageOf(usageNode);
      }
    }

    private void updateRole(String deltaRole) {
      if ("assistant".equals(deltaRole) || ROLE_MODEL.equals(deltaRole)) {
        role = ROLE_MODEL;
      }
    }

    private void appendThinking(String text, List<Part> parts) {
      if (text.isEmpty()) {
        return;
      }
      thinking.append(text);
      parts.add(Part.builder().text(text).thought(true).build());
    }

    private void appendContent(String text, List<Part> parts) {
      if (text.isEmpty()) {
        return;
      }
      content.append(text);
      parts.add(Part.fromText(text));
    }

    private void accumulateToolCalls(JsonNode toolCallsNode) {
      if (!toolCallsNode.isArray()) {
        return;
      }
      for (JsonNode call : toolCallsNode) {
        int index = call.path("index").asInt(toolCalls.size());
        ToolCallState state = toolCalls.computeIfAbsent(index, ignored -> new ToolCallState());
        String id = call.path("id").asText("");
        if (!id.isEmpty()) {
          state.id = id;
        }
        JsonNode function = call.path("function");
        if (function.isMissingNode()) {
          continue;
        }
        String name = function.path("name").asText("");
        if (!name.isEmpty()) {
          state.name = name;
        }
        String arguments = function.path("arguments").asText("");
        if (!arguments.isEmpty()) {
          state.arguments.append(arguments);
        }
      }
    }

    private LlmResponse partial(List<Part> parts) {
      return LlmResponse.builder()
          .partial(true)
          .content(Content.builder().role(role).parts(parts).build())
          .modelVersion(model)
          .usageMetadata(usage)
          .build();
    }

    /** Returns the commit event that carries the full thinking text and the full answer text. */
    private LlmResponse aggregated() {
      List<Part> parts = new ArrayList<>();
      if (thinking.length() > 0) {
        parts.add(Part.builder().text(thinking.toString()).thought(true).build());
      }
      if (content.length() > 0) {
        parts.add(Part.fromText(content.toString()));
      }
      return LlmResponse.builder()
          .content(Content.builder().role(role).parts(parts).build())
          .modelVersion(model)
          .usageMetadata(usage)
          .build();
    }

    /** Returns the final event that carries the finish reason and every accumulated tool call. */
    private LlmResponse finalResponse(String finishReason) {
      List<Part> parts = new ArrayList<>();
      if (!toolCalls.isEmpty()) {
        if (!thinking.isEmpty()) parts.add(Part.builder().text(thinking.toString()).thought(true).build());
        if (!content.isEmpty()) parts.add(Part.fromText(content.toString()));
      }
      for (ToolCallState state : toolCalls.values()) {
        if (state.name.isEmpty()) {
          continue;
        }
        FunctionCall.Builder call = FunctionCall.builder().name(state.name);
        if (!state.id.isEmpty()) {
          call.id(state.id);
        }
        Map<String, Object> arguments = parseArguments(state.arguments.toString());
        if (arguments != null) {
          call.args(arguments);
        }
        parts.add(Part.builder().functionCall(call.build()).build());
      }
      return LlmResponse.builder()
          .content(Content.builder().role(role).parts(parts).build())
          .finishReason(finishReasonOf(finishReason))
          .modelVersion(model)
          .usageMetadata(usage)
          .build();
    }

    private static @Nullable Map<String, Object> parseArguments(String raw) {
      String trimmed = raw == null ? "" : raw.trim();
      if (trimmed.isEmpty()) {
        return Map.of();
      }
      try {
        return MAPPER.readValue(trimmed, new TypeReference<Map<String, Object>>() {});
      } catch (JsonProcessingException error) {
        throw new IllegalStateException("cannot decode the tool call arguments: " + trimmed, error);
      }
    }

    private static String reasoningText(JsonNode node) {
      String reasoning = node.path("reasoning_content").asText("");
      if (reasoning.isEmpty()) {
        reasoning = node.path("reasoning").asText("");
      }
      return reasoning;
    }
  }

  private static @Nullable FinishReason finishReasonOf(String reason) {
    if (reason == null || reason.isEmpty()) {
      return null;
    }
    return switch (reason) {
      case "stop", "tool_calls" -> new FinishReason(FinishReason.Known.STOP.toString());
      case "length" -> new FinishReason(FinishReason.Known.MAX_TOKENS.toString());
      case "content_filter" -> new FinishReason(FinishReason.Known.SAFETY.toString());
      default -> new FinishReason(FinishReason.Known.OTHER.toString());
    };
  }

  private static @Nullable GenerateContentResponseUsageMetadata usageOf(JsonNode usage) {
    if (usage.isMissingNode() || usage.isNull()) {
      return null;
    }
    GenerateContentResponseUsageMetadata.Builder builder =
        GenerateContentResponseUsageMetadata.builder();
    if (usage.hasNonNull("prompt_tokens")) {
      builder.promptTokenCount(usage.get("prompt_tokens").asInt());
    }
    if (usage.hasNonNull("completion_tokens")) {
      builder.candidatesTokenCount(usage.get("completion_tokens").asInt());
    }
    if (usage.hasNonNull("total_tokens")) {
      builder.totalTokenCount(usage.get("total_tokens").asInt());
    }
    JsonNode details = usage.path("completion_tokens_details").path("reasoning_tokens");
    if (details.isInt()) {
      builder.thoughtsTokenCount(details.asInt());
    }
    return builder.build();
  }

  private static final class ToolCallState {
    private String id = "";
    private String name = "";
    private final StringBuilder arguments = new StringBuilder();
  }
}
