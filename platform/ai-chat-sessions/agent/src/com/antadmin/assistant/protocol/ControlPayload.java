package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Payload of the {@code control} directive. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ControlPayload(
    @JsonProperty("processControl") String processControl,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("data") String data)
    implements Payload {

  @Override
  public void validate() {
    if (!ProtocolConstants.PROCESS_START.equals(processControl)
        && !ProtocolConstants.PROCESS_FINISH.equals(processControl)
        && !ProtocolConstants.PROCESS_CONTINUE_REQUEST.equals(processControl)) {
      throw ProtocolException.invalidProcessControl(processControl);
    }
  }
}
