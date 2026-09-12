package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** Structured tool call carried in the {@code ex} field of a {@code tool_call} content frame. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolCallRecord(
    @JsonProperty("toolCallId") String toolCallId,
    @JsonProperty("name") String name,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("args") Map<String, Object> args) {}
