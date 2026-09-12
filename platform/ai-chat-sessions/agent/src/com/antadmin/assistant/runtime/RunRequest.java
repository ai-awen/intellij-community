package com.antadmin.assistant.runtime;

import com.antadmin.assistant.protocol.ContextCheckpointPayload;
import java.util.List;

/**
 * Immutable request of one assistant run. The runtime keeps no server type, so the host maps its own
 * DTO onto this record.
 */
public record RunRequest(
    String taskId,
    String conversationId,
    String userUid,
    String app,
    String providerKey,
    String model,
    String baseUrl,
    String apiKey,
    String toolAccessMode,
    String workingDirectory,
    String clientCapabilitySetId,
    String clientInstanceId,
    List<Message> messages,
    ContextCheckpointPayload contextCheckpoint,
    long contextWindowTokens,
    long usedTokens,
    Double temperature,
    Integer maxTokens) {

  public List<Message> messagesOrEmpty() {
    return messages == null ? List.of() : messages;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** Mutable builder of {@link RunRequest}. */
  public static final class Builder {
    private String taskId = "";
    private String conversationId = "";
    private String userUid = "";
    private String app = "";
    private String providerKey = "";
    private String model = "";
    private String baseUrl = "";
    private String apiKey = "";
    private String toolAccessMode = "";
    private String workingDirectory = "";
    private String clientCapabilitySetId = "";
    private String clientInstanceId = "";
    private List<Message> messages = List.of();
    private ContextCheckpointPayload contextCheckpoint;
    private long contextWindowTokens;
    private long usedTokens;
    private Double temperature;
    private Integer maxTokens;

    public Builder taskId(String value) {
      this.taskId = value;
      return this;
    }

    public Builder conversationId(String value) {
      this.conversationId = value;
      return this;
    }

    public Builder userUid(String value) {
      this.userUid = value;
      return this;
    }

    public Builder app(String value) {
      this.app = value;
      return this;
    }

    public Builder providerKey(String value) {
      this.providerKey = value;
      return this;
    }

    public Builder model(String value) {
      this.model = value;
      return this;
    }

    public Builder baseUrl(String value) {
      this.baseUrl = value;
      return this;
    }

    public Builder apiKey(String value) {
      this.apiKey = value;
      return this;
    }

    public Builder toolAccessMode(String value) {
      this.toolAccessMode = value;
      return this;
    }

    public Builder workingDirectory(String value) {
      this.workingDirectory = value;
      return this;
    }

    public Builder clientCapabilitySetId(String value) {
      this.clientCapabilitySetId = value;
      return this;
    }

    public Builder clientInstanceId(String value) {
      this.clientInstanceId = value;
      return this;
    }

    public Builder messages(List<Message> value) {
      this.messages = value == null ? List.of() : List.copyOf(value);
      return this;
    }

    public Builder contextCheckpoint(ContextCheckpointPayload value) {
      this.contextCheckpoint = value;
      return this;
    }

    public Builder contextWindowTokens(long value) {
      this.contextWindowTokens = value;
      return this;
    }

    public Builder usedTokens(long value) {
      this.usedTokens = value;
      return this;
    }

    public Builder temperature(Double value) {
      this.temperature = value;
      return this;
    }

    public Builder maxTokens(Integer value) {
      this.maxTokens = value;
      return this;
    }

    public RunRequest build() {
      return new RunRequest(
          taskId,
          conversationId,
          userUid,
          app,
          providerKey,
          model,
          baseUrl,
          apiKey,
          toolAccessMode,
          workingDirectory,
          clientCapabilitySetId,
          clientInstanceId,
          messages,
          contextCheckpoint,
          contextWindowTokens,
          usedTokens,
          temperature,
          maxTokens);
    }
  }
}
