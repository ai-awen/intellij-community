package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Payload of the {@code content} directive. One item id groups every incremental update of the same
 * transcript item.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ContentPayload(
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("id") String id,
    @JsonProperty("type") String type,
    @JsonProperty("protocolVersion") String protocolVersion,
    @JsonProperty("status") String status,
    @JsonProperty("data") String data,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("ex") String ex)
    implements Payload {

  /** Applies the default protocol version, as the Go decoder does. */
  public ContentPayload {
    if (protocolVersion == null || protocolVersion.isBlank()) {
      protocolVersion = ProtocolConstants.PROTOCOL_VERSION_DEFAULT;
    }
    if (data == null) {
      data = "";
    }
  }

  @Override
  public void validate() {
    switch (type == null ? "" : type) {
      case ProtocolConstants.CONTENT_TYPE_MARKDOWN,
          ProtocolConstants.CONTENT_TYPE_THINKING,
          ProtocolConstants.CONTENT_TYPE_KNOWLEDGE,
          ProtocolConstants.CONTENT_TYPE_TOOL_CALL,
          ProtocolConstants.CONTENT_TYPE_TOOL_RESULT,
          ProtocolConstants.CONTENT_TYPE_TOOL_APPROVAL,
          ProtocolConstants.CONTENT_TYPE_TOOL_EXECUTION,
          ProtocolConstants.CONTENT_TYPE_TERMINAL -> {}
      default -> throw ProtocolException.invalidContentType(type);
    }
    switch (status == null ? "" : status) {
      case ProtocolConstants.CONTENT_STATUS_START,
          ProtocolConstants.CONTENT_STATUS_LOADING,
          ProtocolConstants.CONTENT_STATUS_RUNNING,
          ProtocolConstants.CONTENT_STATUS_FINISH,
          ProtocolConstants.CONTENT_STATUS_ERROR -> {}
      default -> throw ProtocolException.invalidContentStatus(status);
    }
  }
}
