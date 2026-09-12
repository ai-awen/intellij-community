package com.antadmin.assistant.protocol;

/** Stable wire constants of the assistant protocol. The Go package {@code protocol} owns the source values. */
public final class ProtocolConstants {

  public static final String DIRECTIVE_CONTROL = "control";
  public static final String DIRECTIVE_RENDER = "render";
  public static final String DIRECTIVE_CONTENT = "content";
  public static final String DIRECTIVE_LOADING = "loading";
  public static final String DIRECTIVE_USAGE = "usage";
  public static final String DIRECTIVE_CONTEXT_CHECKPOINT = "context_checkpoint";
  public static final String DIRECTIVE_ERROR = "Error";

  public static final String NAMESPACE_SYSTEM = "System";

  public static final String PROCESS_START = "Start";
  public static final String PROCESS_FINISH = "Finish";
  public static final String PROCESS_CONTINUE_REQUEST = "ContinueRequest";

  public static final String SCENE_AGENT = "agent";

  public static final String PROTOCOL_VERSION_DEFAULT = "default";

  public static final String CONTENT_TYPE_MARKDOWN = "markdown";
  public static final String CONTENT_TYPE_THINKING = "thinking";
  public static final String CONTENT_TYPE_KNOWLEDGE = "knowledge";
  public static final String CONTENT_TYPE_TOOL_CALL = "tool_call";
  public static final String CONTENT_TYPE_TOOL_RESULT = "tool_result";
  public static final String CONTENT_TYPE_TOOL_APPROVAL = "tool_approval";
  public static final String CONTENT_TYPE_TOOL_EXECUTION = "tool_execution";
  public static final String CONTENT_TYPE_TERMINAL = "terminal";

  public static final String TOOL_APPROVAL_STATUS_PENDING = "pending";
  public static final String TOOL_APPROVAL_STATUS_APPROVED = "approved";
  public static final String TOOL_APPROVAL_STATUS_REJECTED = "rejected";

  public static final String TOOL_EXECUTION_STATUS_REQUESTED = "requested";
  public static final String TOOL_EXECUTION_STATUS_COMPLETED = "completed";
  public static final String TOOL_EXECUTION_STATUS_FAILED = "failed";
  public static final String TOOL_EXECUTION_STATUS_CANCELLED = "cancelled";
  public static final String TOOL_EXECUTION_STATUS_TIMEOUT = "timeout";

  public static final String CONTENT_STATUS_START = "start";
  public static final String CONTENT_STATUS_LOADING = "loading";
  public static final String CONTENT_STATUS_RUNNING = "running";
  public static final String CONTENT_STATUS_FINISH = "finish";
  public static final String CONTENT_STATUS_ERROR = "error";

  public static final String LOADING_TYPE_THINKING = "thinking";

  public static final String LOADING_STATUS_INIT = "init";
  public static final String LOADING_STATUS_START = "start";
  public static final String LOADING_STATUS_RUNNING = "running";
  public static final String LOADING_STATUS_FINISH = "finish";

  public static final String USAGE_SCOPE_TURN = "turn";
  public static final String USAGE_SCOPE_LOOP = "loop";
  public static final String USAGE_SCOPE_CONVERSATION = "conversation";

  public static final String USAGE_STATUS_RUNNING = "running";
  public static final String USAGE_STATUS_FINISH = "finish";

  /** Request validation, configuration or client request failure. */
  public static final String ERROR_CODE_ASSISTANT_REQUEST = "1700";
  /** Third-party model or provider failure. */
  public static final String ERROR_CODE_ASSISTANT_UPSTREAM = "1701";
  /** Assistant runtime, state or stream failure. */
  public static final String ERROR_CODE_ASSISTANT_STREAM = "1702";

  public static final String ERROR_TITLE_ASSISTANT_REQUEST = "助手请求错误";
  public static final String ERROR_TITLE_ASSISTANT_UPSTREAM = "模型服务错误";
  public static final String ERROR_TITLE_ASSISTANT_STREAM = "助手运行错误";

  public static final String ERROR_MESSAGE_DEFAULT = "AI助手任务失败";

  public static final String ADK_CUSTOM_METADATA_ASSISTANT_FRAME = "assistantFrame";

  private ProtocolConstants() {}

  /** Returns the stable user-facing title for one assistant error code. */
  public static String errorTitleForCode(String code) {
    String trimmed = code == null ? "" : code.trim();
    return switch (trimmed) {
      case ERROR_CODE_ASSISTANT_REQUEST -> ERROR_TITLE_ASSISTANT_REQUEST;
      case ERROR_CODE_ASSISTANT_UPSTREAM -> ERROR_TITLE_ASSISTANT_UPSTREAM;
      case ERROR_CODE_ASSISTANT_STREAM -> ERROR_TITLE_ASSISTANT_STREAM;
      default -> trimmed;
    };
  }

  public static boolean isToolApprovalStatus(String status) {
    return TOOL_APPROVAL_STATUS_PENDING.equals(status)
        || TOOL_APPROVAL_STATUS_APPROVED.equals(status)
        || TOOL_APPROVAL_STATUS_REJECTED.equals(status);
  }

  public static boolean isToolExecutionStatus(String status) {
    return TOOL_EXECUTION_STATUS_REQUESTED.equals(status)
        || TOOL_EXECUTION_STATUS_COMPLETED.equals(status)
        || TOOL_EXECUTION_STATUS_FAILED.equals(status)
        || TOOL_EXECUTION_STATUS_CANCELLED.equals(status)
        || TOOL_EXECUTION_STATUS_TIMEOUT.equals(status);
  }
}
