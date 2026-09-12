package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** One ADK tool confirmation that the client shows and decides. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolApprovalRecord(
    @JsonProperty("id") String id,
    @JsonProperty("toolCallId") String toolCallId,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("toolName") String toolName,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("args") Map<String, Object> args,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("hint") String hint,
    @JsonProperty("status") String status) {}
