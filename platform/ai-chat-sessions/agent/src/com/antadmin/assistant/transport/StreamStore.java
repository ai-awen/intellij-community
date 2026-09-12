package com.antadmin.assistant.transport;

import java.time.Duration;
import java.util.List;

/** Persists replayable assistant frames of one task. */
public interface StreamStore {

  void push(String taskId, String payload);

  /**
   * Reads the records after {@code lastId}.
   *
   * @return the records of {@code taskId} and the new cursor
   */
  PullResult pull(String taskId, String lastId, int count, Duration block);

  void ack(List<String> messageIds);

  void deleteTask(String taskId);

  /** Result of one pull. {@code nextId} advances even when no record belongs to the task. */
  record PullResult(List<Envelope> envelopes, String nextId) {}
}
