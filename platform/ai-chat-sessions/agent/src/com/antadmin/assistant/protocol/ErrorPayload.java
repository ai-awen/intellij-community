package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Payload of the {@code Error} directive. It only carries the reserved 1700-1799 codes. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ErrorPayload(
    @JsonProperty("code") String code,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("title") String title,
    @JsonProperty("message") String message,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("data") String data)
    implements Payload {

  /** Trims every field and derives the title from the code, as the Go decoder does. */
  public ErrorPayload {
    code = code == null ? "" : code.trim();
    title = title == null ? "" : title.trim();
    if (title.isEmpty()) {
      title = ProtocolConstants.errorTitleForCode(code);
    }
    message = message == null ? "" : message.trim();
    data = data == null ? "" : data.trim();
  }

  @Override
  public void validate() {
    switch (code) {
      case ProtocolConstants.ERROR_CODE_ASSISTANT_STREAM,
          ProtocolConstants.ERROR_CODE_ASSISTANT_REQUEST,
          ProtocolConstants.ERROR_CODE_ASSISTANT_UPSTREAM -> {}
      default -> throw ProtocolException.invalidAssistantErrorCode(code);
    }
    if (message.isBlank()) {
      throw ProtocolException.missingAssistantErrorMessage();
    }
  }
}
