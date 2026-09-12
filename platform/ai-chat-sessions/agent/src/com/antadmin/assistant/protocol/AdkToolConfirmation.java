package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** ADK tool confirmation entry of {@link AdkEventActions}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AdkToolConfirmation(
    @JsonProperty("hint") String hint,
    @JsonProperty("confirmed") boolean confirmed,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) @JsonProperty("payload") Map<String, Object> payload) {}
