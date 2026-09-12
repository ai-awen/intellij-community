package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** Payload of the {@code usage} directive. Every token count stays at or above zero. */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public record UsagePayload(
    @JsonInclude(JsonInclude.Include.ALWAYS) @JsonProperty("scope") String scope,
    @JsonInclude(JsonInclude.Include.ALWAYS) @JsonProperty("status") String status,
    @JsonProperty("provider") String provider,
    @JsonProperty("model") String model,
    @JsonProperty("inputTokens") long inputTokens,
    @JsonProperty("outputTokens") long outputTokens,
    @JsonProperty("reasoningTokens") long reasoningTokens,
    @JsonProperty("cacheReadInputTokens") long cacheReadInputTokens,
    @JsonProperty("toolInputTokens") long toolInputTokens,
    @JsonProperty("totalTokens") long totalTokens,
    @JsonProperty("requestId") String requestId,
    @JsonProperty("createdAt") String createdAt,
    @JsonProperty("metadata") Map<String, Object> metadata)
    implements Payload {

  @Override
  public void validate() {
    switch (scope == null ? "" : scope) {
      case ProtocolConstants.USAGE_SCOPE_TURN,
          ProtocolConstants.USAGE_SCOPE_LOOP,
          ProtocolConstants.USAGE_SCOPE_CONVERSATION -> {}
      default -> throw ProtocolException.invalidUsageScope(scope);
    }
    switch (status == null ? "" : status) {
      case ProtocolConstants.USAGE_STATUS_RUNNING, ProtocolConstants.USAGE_STATUS_FINISH -> {}
      default -> throw ProtocolException.invalidUsageStatus(status);
    }
    if (inputTokens < 0
        || outputTokens < 0
        || reasoningTokens < 0
        || cacheReadInputTokens < 0
        || toolInputTokens < 0
        || totalTokens < 0) {
      throw ProtocolException.invalidUsageValue();
    }
  }

  public static Builder builder() {
    return new Builder();
  }

  /** Mutable builder. It keeps the caller free of the long positional constructor. */
  public static final class Builder {
    private String scope = ProtocolConstants.USAGE_SCOPE_TURN;
    private String status = ProtocolConstants.USAGE_STATUS_RUNNING;
    private String provider;
    private String model;
    private long inputTokens;
    private long outputTokens;
    private long reasoningTokens;
    private long cacheReadInputTokens;
    private long toolInputTokens;
    private long totalTokens;
    private String requestId;
    private String createdAt;
    private Map<String, Object> metadata;

    public Builder scope(String value) {
      this.scope = value;
      return this;
    }

    public Builder status(String value) {
      this.status = value;
      return this;
    }

    public Builder provider(String value) {
      this.provider = value;
      return this;
    }

    public Builder model(String value) {
      this.model = value;
      return this;
    }

    public Builder inputTokens(long value) {
      this.inputTokens = value;
      return this;
    }

    public Builder outputTokens(long value) {
      this.outputTokens = value;
      return this;
    }

    public Builder reasoningTokens(long value) {
      this.reasoningTokens = value;
      return this;
    }

    public Builder cacheReadInputTokens(long value) {
      this.cacheReadInputTokens = value;
      return this;
    }

    public Builder toolInputTokens(long value) {
      this.toolInputTokens = value;
      return this;
    }

    public Builder totalTokens(long value) {
      this.totalTokens = value;
      return this;
    }

    public Builder requestId(String value) {
      this.requestId = value;
      return this;
    }

    public Builder createdAt(String value) {
      this.createdAt = value;
      return this;
    }

    public Builder metadata(Map<String, Object> value) {
      this.metadata = value;
      return this;
    }

    public UsagePayload build() {
      return new UsagePayload(
          scope,
          status,
          provider,
          model,
          inputTokens,
          outputTokens,
          reasoningTokens,
          cacheReadInputTokens,
          toolInputTokens,
          totalTokens,
          requestId,
          createdAt,
          metadata);
    }
  }
}
