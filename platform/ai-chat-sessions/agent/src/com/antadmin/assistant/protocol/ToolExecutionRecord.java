package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** One server-authorized client tool execution attempt. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolExecutionRecord(
    @JsonProperty("taskId") String taskId,
    @JsonProperty("invocationId") String invocationId,
    @JsonProperty("toolCallId") String toolCallId,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("confirmationId") String confirmationId,
    @JsonProperty("executionId") String executionId,
    @JsonProperty("expiresAt") long expiresAt,
    @JsonProperty("capabilityId") String capabilityId,
    @JsonProperty("toolName") String toolName,
    @JsonProperty("executionTarget") String executionTarget,
    @JsonProperty("status") String status,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("args") Map<String, Object> args,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("error") String error) {}
