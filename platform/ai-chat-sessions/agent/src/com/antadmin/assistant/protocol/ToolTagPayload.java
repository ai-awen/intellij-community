package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/**
 * Complete invocation snapshot embedded in Markdown. It is presentation data only, because the
 * runtime keeps the ADK execution.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolTagPayload(
    @JsonProperty("toolCallId") String toolCallId,
    @JsonProperty("name") String name,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("protocolVersion") String protocolVersion,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("args") Map<String, Object> args,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("result") Map<String, Object> result,
    @JsonInclude(JsonInclude.Include.NON_NULL) @JsonProperty("approval") ToolApprovalRecord approval,
    @JsonInclude(JsonInclude.Include.NON_NULL) @JsonProperty("execution") ToolExecutionRecord execution) {}
