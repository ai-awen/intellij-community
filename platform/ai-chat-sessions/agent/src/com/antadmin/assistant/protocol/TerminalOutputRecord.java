package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One streamed stdout or stderr channel of a one-shot command execution. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TerminalOutputRecord(
    @JsonProperty("sessionId") String sessionId,
    @JsonProperty("stream") String stream,
    @JsonProperty("sequence") int sequence,
    @JsonProperty("toolCallId") String toolCallId,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("toolName") String toolName) {}
