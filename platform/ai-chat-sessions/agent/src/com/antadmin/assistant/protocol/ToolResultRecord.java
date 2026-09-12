package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** Structured tool result carried in the {@code ex} field of a {@code tool_result} content frame. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolResultRecord(
    @JsonProperty("toolCallId") String toolCallId,
    @JsonProperty("name") String name,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("result") Map<String, Object> result) {}
