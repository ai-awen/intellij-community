package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** ADK event actions. Every map stays present, because the strict decoder rejects a null map. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AdkEventActions(
    @JsonProperty("stateDelta") Map<String, Object> stateDelta,
    @JsonProperty("artifactDelta") Map<String, Long> artifactDelta,
    @JsonProperty("requestedAuthConfigs") Map<String, Object> requestedAuthConfigs,
    @JsonProperty("requestedToolConfirmations")
        Map<String, AdkToolConfirmation> requestedToolConfirmations) {}
