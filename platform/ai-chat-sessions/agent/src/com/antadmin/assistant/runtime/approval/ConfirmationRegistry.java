package com.antadmin.assistant.runtime.approval;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;

/**
 * Coordinates one pending tool confirmation between the HTTP thread and the tool thread. The tool
 * thread waits for the decision, and the confirmation endpoint hands it over.
 */
public final class ConfirmationRegistry {

  private final Map<String, SynchronousQueue<Boolean>> pending = new ConcurrentHashMap<>();

  /**
   * Creates the wait queue before the tool thread blocks. Call this before the pending approval
   * frame, so a fast client decision still reaches the tool.
   */
  public void prepare(String taskId, String confirmationId) {
    pending.computeIfAbsent(key(taskId, confirmationId), ignored -> new SynchronousQueue<>());
  }

  /**
   * Blocks until the user decides, or until the timeout expires.
   *
   * @return the decision, or empty on a timeout
   */
  public Optional<Boolean> awaitDecision(String taskId, String confirmationId, Duration timeout) {
    String key = key(taskId, confirmationId);
    SynchronousQueue<Boolean> queue = pending.computeIfAbsent(key, ignored -> new SynchronousQueue<>());
    try {
      Boolean decision = queue.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
      return Optional.ofNullable(decision);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    } finally {
      pending.remove(key);
    }
  }

  /**
   * Hands one decision to the waiting tool thread.
   *
   * @return true when a tool thread accepted the decision
   */
  public boolean submit(String taskId, String confirmationId, boolean confirmed) {
    SynchronousQueue<Boolean> queue = pending.get(key(taskId, confirmationId));
    if (queue == null) {
      return false;
    }
    try {
      return queue.offer(confirmed, 1, TimeUnit.SECONDS);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  /** Drops every pending confirmation of one task. */
  public void clear(String taskId) {
    String prefix = taskId + '\u0000';
    pending.keySet().removeIf(key -> key.startsWith(prefix));
  }

  private static String key(String taskId, String confirmationId) {
    return taskId + '\u0000' + confirmationId;
  }
}
