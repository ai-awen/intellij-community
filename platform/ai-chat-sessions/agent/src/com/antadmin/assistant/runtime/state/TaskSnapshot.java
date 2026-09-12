package com.antadmin.assistant.runtime.state;

import com.antadmin.assistant.protocol.UsagePayload;
import java.util.List;
import java.util.Map;

/**
 * Snapshot of one assistant task. The host persists it, so a reconnect can report the state without
 * a replay of the whole stream.
 */
public record TaskSnapshot(
    String taskId,
    String conversationId,
    String userUid,
    String invocationId,
    Status status,
    UsagePayload usage,
    boolean usageAvailable,
    boolean usageComplete,
    List<String> pendingConfirmationIds,
    Map<String, Object> attributes) {

  /** Lifecycle state of one task. */
  public enum Status {
    RUNNING,
    WAITING_CONFIRMATION,
    WAITING_CLIENT_TOOL,
    FINISHED,
    CANCELLED,
    FAILED
  }

  public TaskSnapshot withStatus(Status next) {
    return new TaskSnapshot(
        taskId,
        conversationId,
        userUid,
        invocationId,
        next,
        usage,
        usageAvailable,
        usageComplete,
        pendingConfirmationIds,
        attributes);
  }

  public TaskSnapshot withUsage(UsagePayload next, boolean complete) {
    return new TaskSnapshot(
        taskId,
        conversationId,
        userUid,
        invocationId,
        status,
        next,
        next != null,
        complete,
        pendingConfirmationIds,
        attributes);
  }

  public TaskSnapshot withPendingConfirmationIds(List<String> next) {
    return new TaskSnapshot(
        taskId,
        conversationId,
        userUid,
        invocationId,
        status,
        usage,
        usageAvailable,
        usageComplete,
        next == null ? List.of() : List.copyOf(next),
        attributes);
  }

  public static TaskSnapshot running(
      String taskId, String conversationId, String userUid, String invocationId) {
    return new TaskSnapshot(
        taskId,
        conversationId,
        userUid,
        invocationId,
        Status.RUNNING,
        null,
        false,
        false,
        List.of(),
        Map.of());
  }
}
