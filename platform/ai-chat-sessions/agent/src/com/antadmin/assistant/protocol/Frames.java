package com.antadmin.assistant.protocol;

import java.util.List;

/** Factories and extractors of every protocol frame. It mirrors the Go {@code New*Frame} helpers. */
public final class Frames {

  private Frames() {}

  public static Frame control(String processControl) {
    return control(processControl, "");
  }

  public static Frame control(String processControl, String data) {
    return new Frame(
        Header.of(ProtocolConstants.DIRECTIVE_CONTROL), new ControlPayload(processControl, data));
  }

  public static Frame start() {
    return control(ProtocolConstants.PROCESS_START);
  }

  public static Frame finish() {
    return control(ProtocolConstants.PROCESS_FINISH);
  }

  public static Frame render(String scene) {
    return new Frame(Header.of(ProtocolConstants.DIRECTIVE_RENDER), new RenderPayload(scene));
  }

  public static Frame renderAgent() {
    return render(ProtocolConstants.SCENE_AGENT);
  }

  public static Frame content(String itemId, String itemType, String status, String data) {
    return versionedContent(
        itemId, itemType, ProtocolConstants.PROTOCOL_VERSION_DEFAULT, status, data);
  }

  public static Frame contentWithEx(
      String itemId, String itemType, String status, String data, String ex) {
    return versionedContentWithEx(
        itemId, itemType, ProtocolConstants.PROTOCOL_VERSION_DEFAULT, status, data, ex);
  }

  public static Frame versionedContent(
      String itemId, String itemType, String protocolVersion, String status, String data) {
    return versionedContentWithEx(itemId, itemType, protocolVersion, status, data, "");
  }

  public static Frame versionedContentWithEx(
      String itemId,
      String itemType,
      String protocolVersion,
      String status,
      String data,
      String ex) {
    return new Frame(
        Header.of(ProtocolConstants.DIRECTIVE_CONTENT),
        new ContentPayload(
            itemId, itemType, protocolVersion == null ? null : protocolVersion.trim(), status, data, ex));
  }

  public static Frame loading(String id, String loadingType, String status, String text) {
    return new Frame(
        Header.of(ProtocolConstants.DIRECTIVE_LOADING),
        new LoadingPayload(id, loadingType, status, text));
  }

  public static Frame usage(UsagePayload payload) {
    return new Frame(Header.of(ProtocolConstants.DIRECTIVE_USAGE), payload);
  }

  /** Publishes the latest durable conversation summary. */
  public static Frame contextCheckpoint(ContextCheckpointPayload payload) {
    return new Frame(Header.of(ProtocolConstants.DIRECTIVE_CONTEXT_CHECKPOINT), payload);
  }

  public static Frame markdown(String itemId, String status, String data) {
    return content(itemId, ProtocolConstants.CONTENT_TYPE_MARKDOWN, status, data);
  }

  public static Frame thinking(String itemId, String status, String data) {
    return content(itemId, ProtocolConstants.CONTENT_TYPE_THINKING, status, data);
  }

  public static Frame toolCall(ToolCallRecord record) {
    return versionedToolCall(record, ProtocolConstants.PROTOCOL_VERSION_DEFAULT);
  }

  public static Frame versionedToolCall(ToolCallRecord record, String protocolVersion) {
    if (isBlank(record.toolCallId()) || isBlank(record.name())) {
      throw ProtocolException.missingPayload();
    }
    String version = protocolVersion == null ? "" : protocolVersion.trim();
    if (version.isEmpty()) {
      throw ProtocolException.missingPayload();
    }
    return versionedContentWithEx(
        transcriptFrameId("assistant-tool-call", record.toolCallId(), record.name()),
        ProtocolConstants.CONTENT_TYPE_TOOL_CALL,
        version,
        ProtocolConstants.CONTENT_STATUS_FINISH,
        "",
        ProtocolCodec.marshalContentEx(record));
  }

  public static Frame toolResult(ToolResultRecord record) {
    return versionedToolResult(record, ProtocolConstants.PROTOCOL_VERSION_DEFAULT);
  }

  public static Frame versionedToolResult(ToolResultRecord record, String protocolVersion) {
    if (isBlank(record.toolCallId()) || isBlank(record.name())) {
      throw ProtocolException.missingPayload();
    }
    String version = protocolVersion == null ? "" : protocolVersion.trim();
    if (version.isEmpty()) {
      throw ProtocolException.missingPayload();
    }
    return versionedContentWithEx(
        transcriptFrameId("assistant-tool-result", record.toolCallId(), record.name()),
        ProtocolConstants.CONTENT_TYPE_TOOL_RESULT,
        version,
        ProtocolConstants.CONTENT_STATUS_FINISH,
        "",
        ProtocolCodec.marshalContentEx(record));
  }

  /** Creates one stable stream item for a pending or a completed approval. */
  public static Frame toolApproval(ToolApprovalRecord record) {
    return versionedToolApproval(record, ProtocolConstants.PROTOCOL_VERSION_DEFAULT);
  }

  public static Frame versionedToolApproval(ToolApprovalRecord record, String protocolVersion) {
    if (isBlank(record.id())
        || isBlank(record.toolCallId())
        || !ProtocolConstants.isToolApprovalStatus(record.status())) {
      throw ProtocolException.missingPayload();
    }
    String version = protocolVersion == null ? "" : protocolVersion.trim();
    if (version.isEmpty()) {
      throw ProtocolException.missingPayload();
    }
    String contentStatus =
        ProtocolConstants.TOOL_APPROVAL_STATUS_PENDING.equals(record.status())
            ? ProtocolConstants.CONTENT_STATUS_RUNNING
            : ProtocolConstants.CONTENT_STATUS_FINISH;
    return versionedContentWithEx(
        transcriptFrameId("assistant-tool-approval", record.id(), record.toolName()),
        ProtocolConstants.CONTENT_TYPE_TOOL_APPROVAL,
        version,
        contentStatus,
        "",
        ProtocolCodec.marshalContentEx(record));
  }

  /** Creates one stable stream item for a single client execution attempt. */
  public static Frame toolExecution(ToolExecutionRecord record) {
    if (isBlank(record.executionId())
        || isBlank(record.toolCallId())
        || isBlank(record.toolName())
        || record.expiresAt() <= 0
        || !ProtocolConstants.isToolExecutionStatus(record.status())) {
      throw ProtocolException.invalidContentStatus(record.status());
    }
    String contentStatus =
        ProtocolConstants.TOOL_EXECUTION_STATUS_REQUESTED.equals(record.status())
            ? ProtocolConstants.CONTENT_STATUS_RUNNING
            : ProtocolConstants.CONTENT_STATUS_FINISH;
    return contentWithEx(
        transcriptFrameId("assistant-tool-execution", record.executionId(), record.toolName()),
        ProtocolConstants.CONTENT_TYPE_TOOL_EXECUTION,
        contentStatus,
        "",
        ProtocolCodec.marshalContentEx(record));
  }

  public static Frame error(String message) {
    return error(ProtocolConstants.ERROR_CODE_ASSISTANT_STREAM, message, "");
  }

  public static Frame error(String code, String message, String data) {
    String resolvedCode = code == null ? "" : code.trim();
    if (resolvedCode.isEmpty()) {
      resolvedCode = ProtocolConstants.ERROR_CODE_ASSISTANT_STREAM;
    }
    String resolvedMessage = message == null ? "" : message.trim();
    if (resolvedMessage.isEmpty()) {
      resolvedMessage = ProtocolConstants.ERROR_MESSAGE_DEFAULT;
    }
    return new Frame(
        Header.of(ProtocolConstants.NAMESPACE_SYSTEM, ProtocolConstants.DIRECTIVE_ERROR),
        new ErrorPayload(
            resolvedCode,
            ProtocolConstants.errorTitleForCode(resolvedCode),
            resolvedMessage,
            data == null ? "" : data.trim()));
  }

  public static Frame requestError(String message) {
    return error(ProtocolConstants.ERROR_CODE_ASSISTANT_REQUEST, message, "");
  }

  public static Frame upstreamError(String message) {
    return error(ProtocolConstants.ERROR_CODE_ASSISTANT_UPSTREAM, message, "");
  }

  public static List<Frame> errorAndFinish(String code, String message, String data) {
    return List.of(error(code, message, data), finish());
  }

  /**
   * Serializes one complete tool invocation as a self-contained Markdown tag. The HTML escaping of
   * the codec stops a result string from closing the tag early.
   */
  public static String marshalToolMarkdownTag(ToolTagPayload payload) {
    if (isBlank(payload.toolCallId()) || isBlank(payload.name())) {
      throw ProtocolException.missingPayload();
    }
    return "<tool>" + ProtocolCodec.marshalContentEx(payload) + "</tool>";
  }

  /** Returns the tool call of a {@code tool_call} frame, or null for any other frame. */
  public static ToolCallRecord toolCallFromFrame(Frame frame) {
    ContentPayload content = frame.content();
    if (content == null || !ProtocolConstants.CONTENT_TYPE_TOOL_CALL.equals(content.type())) {
      return null;
    }
    if (isBlank(content.ex())) {
      throw ProtocolException.missingPayload();
    }
    ToolCallRecord record = ProtocolCodec.unmarshalContentEx(content.ex(), ToolCallRecord.class);
    if (isBlank(record.toolCallId()) || isBlank(record.name())) {
      throw ProtocolException.missingPayload();
    }
    return record;
  }

  /** Returns the tool result of a {@code tool_result} frame, or null for any other frame. */
  public static ToolResultRecord toolResultFromFrame(Frame frame) {
    ContentPayload content = frame.content();
    if (content == null || !ProtocolConstants.CONTENT_TYPE_TOOL_RESULT.equals(content.type())) {
      return null;
    }
    if (isBlank(content.ex())) {
      throw ProtocolException.missingPayload();
    }
    ToolResultRecord record = ProtocolCodec.unmarshalContentEx(content.ex(), ToolResultRecord.class);
    if (isBlank(record.toolCallId()) || isBlank(record.name())) {
      throw ProtocolException.missingPayload();
    }
    return record;
  }

  /** Returns the approval of a {@code tool_approval} frame, or null for any other frame. */
  public static ToolApprovalRecord toolApprovalFromFrame(Frame frame) {
    ContentPayload content = frame.content();
    if (content == null || !ProtocolConstants.CONTENT_TYPE_TOOL_APPROVAL.equals(content.type())) {
      return null;
    }
    if (isBlank(content.ex())) {
      throw ProtocolException.missingPayload();
    }
    ToolApprovalRecord record =
        ProtocolCodec.unmarshalContentEx(content.ex(), ToolApprovalRecord.class);
    if (isBlank(record.id())
        || isBlank(record.toolCallId())
        || !ProtocolConstants.isToolApprovalStatus(record.status())) {
      throw ProtocolException.invalidContentStatus(record.status());
    }
    return record;
  }

  /** Returns the execution of a {@code tool_execution} frame, or null for any other frame. */
  public static ToolExecutionRecord toolExecutionFromFrame(Frame frame) {
    ContentPayload content = frame.content();
    if (content == null || !ProtocolConstants.CONTENT_TYPE_TOOL_EXECUTION.equals(content.type())) {
      return null;
    }
    if (isBlank(content.ex())) {
      throw ProtocolException.missingPayload();
    }
    ToolExecutionRecord record =
        ProtocolCodec.unmarshalContentEx(content.ex(), ToolExecutionRecord.class);
    if (isBlank(record.executionId())
        || isBlank(record.toolCallId())
        || isBlank(record.toolName())
        || !ProtocolConstants.isToolExecutionStatus(record.status())) {
      throw ProtocolException.invalidContentStatus(record.status());
    }
    return record;
  }

  static String transcriptFrameId(String prefix, String id, String name) {
    String resolvedId = id == null ? "" : id.trim();
    if (!resolvedId.isEmpty()) {
      return prefix + '-' + resolvedId;
    }
    String resolvedName = name == null ? "" : name.trim();
    if (!resolvedName.isEmpty()) {
      return prefix + '-' + resolvedName;
    }
    return prefix;
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
