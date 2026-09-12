package com.antadmin.assistant.runtime.adapter;

import com.antadmin.assistant.protocol.Frame;
import com.antadmin.assistant.protocol.Frames;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.protocol.ToolApprovalRecord;
import com.antadmin.assistant.protocol.ToolCallRecord;
import com.antadmin.assistant.protocol.ToolResultRecord;
import com.antadmin.assistant.protocol.UsagePayload;
import com.google.adk.events.Event;
import com.google.adk.events.ToolConfirmation;
import com.google.genai.types.Content;
import com.google.genai.types.FunctionCall;
import com.google.genai.types.FunctionResponse;
import com.google.genai.types.GenerateContentResponseUsageMetadata;
import com.google.genai.types.Part;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Translates one ADK event into the assistant protocol frames. The text of one invocation keeps one
 * stable item id, so the client appends the increments to the same transcript item.
 */
public final class AdkEventAdapter {

  private final String markdownItemId;
  private final String thinkingItemId;
  private final String provider;
  private final String model;

  public AdkEventAdapter(String invocationId, String provider, String model) {
    this.markdownItemId = "assistant-markdown-" + invocationId;
    this.thinkingItemId = "assistant-thinking-" + invocationId;
    this.provider = provider;
    this.model = model;
  }

  /** Returns every frame of one ADK event, in emit order. */
  public List<Frame> frames(Event event) {
    List<Frame> frames = new ArrayList<>();
    boolean partial = event.partial().orElse(false);
    String status =
        partial ? ProtocolConstants.CONTENT_STATUS_RUNNING : ProtocolConstants.CONTENT_STATUS_FINISH;

    Content content = event.content().orElse(null);
    if (content != null) {
      for (Part part : content.parts().orElse(List.of())) {
        String text = part.text().orElse("");
        if (!text.isEmpty()) {
          boolean thought = part.thought().orElse(false);
          if (thought) {
            frames.add(Frames.thinking(thinkingItemId, status, text));
          } else {
            frames.add(Frames.markdown(markdownItemId, status, text));
          }
        }
      }
    }

    for (FunctionCall call : event.functionCalls()) {
      String toolCallId = call.id().orElse("");
      String name = call.name().orElse("");
      if (toolCallId.isEmpty() || name.isEmpty()) {
        continue;
      }
      frames.add(Frames.toolCall(new ToolCallRecord(toolCallId, name, call.args().orElse(null))));
    }

    for (FunctionResponse response : event.functionResponses()) {
      String toolCallId = response.id().orElse("");
      String name = response.name().orElse("");
      if (toolCallId.isEmpty() || name.isEmpty()) {
        continue;
      }
      frames.add(
          Frames.toolResult(new ToolResultRecord(toolCallId, name, response.response().orElse(null))));
    }

    frames.addAll(approvalFrames(event));

    GenerateContentResponseUsageMetadata usage = event.usageMetadata().orElse(null);
    if (usage != null) {
      frames.add(Frames.usage(usagePayload(usage, partial)));
    }

    String errorMessage = event.errorMessage().orElse("");
    if (!errorMessage.isEmpty()) {
      frames.add(Frames.upstreamError(errorMessage));
    }
    return frames;
  }

  /** Returns one pending approval frame per requested tool confirmation. */
  public List<Frame> approvalFrames(Event event) {
    List<Frame> frames = new ArrayList<>();
    if (event.actions() == null) {
      return frames;
    }
    Map<String, ToolConfirmation> confirmations = event.actions().requestedToolConfirmations();
    if (confirmations == null || confirmations.isEmpty()) {
      return frames;
    }
    Map<String, String> toolNames = toolNamesByCallId(event);
    for (Map.Entry<String, ToolConfirmation> entry : confirmations.entrySet()) {
      ToolConfirmation confirmation = entry.getValue();
      if (confirmation == null || confirmation.confirmed()) {
        continue;
      }
      frames.add(
          Frames.toolApproval(
              new ToolApprovalRecord(
                  entry.getKey(),
                  entry.getKey(),
                  toolNames.getOrDefault(entry.getKey(), ""),
                  payloadArgs(confirmation),
                  confirmation.hint(),
                  ProtocolConstants.TOOL_APPROVAL_STATUS_PENDING)));
    }
    return frames;
  }

  private static Map<String, String> toolNamesByCallId(Event event) {
    Map<String, String> names = new java.util.LinkedHashMap<>();
    for (FunctionCall call : event.functionCalls()) {
      call.id().ifPresent(id -> names.put(id, call.name().orElse("")));
    }
    return names;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> payloadArgs(ToolConfirmation confirmation) {
    Object payload = confirmation.payload();
    if (payload instanceof Map<?, ?> map) {
      return (Map<String, Object>) map;
    }
    return null;
  }

  private UsagePayload usagePayload(GenerateContentResponseUsageMetadata usage, boolean partial) {
    return UsagePayload.builder()
        .scope(ProtocolConstants.USAGE_SCOPE_TURN)
        .status(
            partial ? ProtocolConstants.USAGE_STATUS_RUNNING : ProtocolConstants.USAGE_STATUS_FINISH)
        .provider(provider)
        .model(model)
        .inputTokens(usage.promptTokenCount().orElse(0))
        .outputTokens(usage.candidatesTokenCount().orElse(0))
        .reasoningTokens(usage.thoughtsTokenCount().orElse(0))
        .cacheReadInputTokens(usage.cachedContentTokenCount().orElse(0))
        .toolInputTokens(usage.toolUsePromptTokenCount().orElse(0))
        .totalTokens(usage.totalTokenCount().orElse(0))
        .build();
  }
}
