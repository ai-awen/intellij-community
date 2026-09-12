package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Payload of the {@code loading} directive. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LoadingPayload(
    @JsonProperty("id") String id,
    @JsonProperty("type") String type,
    @JsonProperty("status") String status,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("text") String text)
    implements Payload {

  @Override
  public void validate() {
    if (id == null || id.isBlank()) {
      throw ProtocolException.invalidLoadingId();
    }
    if (type == null || type.isBlank()) {
      throw ProtocolException.invalidLoadingType();
    }
    switch (status == null ? "" : status) {
      case ProtocolConstants.LOADING_STATUS_INIT,
          ProtocolConstants.LOADING_STATUS_START,
          ProtocolConstants.LOADING_STATUS_RUNNING,
          ProtocolConstants.LOADING_STATUS_FINISH -> {}
      default -> throw ProtocolException.invalidLoadingStatus(status);
    }
  }
}
