package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/**
 * ADK-compatible event wrapper. The assistant render frame travels in
 * {@code customMetadata.assistantFrame}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AdkEvent(
    @JsonProperty("id") String id,
    @JsonProperty("invocationId") String invocationId,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("author") String author,
    @JsonProperty("actions") AdkEventActions actions,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("customMetadata")
        Map<String, Object> customMetadata,
    @JsonProperty("timestamp") long timestamp) {}
