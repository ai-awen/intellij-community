package com.antadmin.assistant.runtime;

import com.antadmin.assistant.protocol.ToolCallRecord;
import java.util.List;
import java.util.Map;

/** One assistant message of the request. It mirrors the wire message of the Go service. */
public record Message(
    String messageId,
    String role,
    String content,
    List<MessagePart> parts,
    List<ToolCallRecord> toolCalls,
    String toolCallId,
    String name,
    Map<String, Object> toolResult) {

  public static final String ROLE_SYSTEM = "system";
  public static final String ROLE_USER = "user";
  public static final String ROLE_ASSISTANT = "assistant";
  public static final String ROLE_TOOL = "tool";

  public static Message user(String content) {
    return new Message("", ROLE_USER, content, List.of(), List.of(), "", "", Map.of());
  }

  public List<MessagePart> partsOrEmpty() {
    return parts == null ? List.of() : parts;
  }

  public List<ToolCallRecord> toolCallsOrEmpty() {
    return toolCalls == null ? List.of() : toolCalls;
  }
}
