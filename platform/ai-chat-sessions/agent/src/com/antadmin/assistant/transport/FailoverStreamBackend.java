package com.antadmin.assistant.transport;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Falls back to a second backend after the first failure of the primary. The switch stays permanent
 * for the life of the process, exactly like the Go failover backend.
 */
public final class FailoverStreamBackend implements StreamBackend {

  private final StreamBackend primary;
  private final StreamBackend fallback;
  private final AtomicBoolean failed = new AtomicBoolean();

  public FailoverStreamBackend(StreamBackend primary, StreamBackend fallback) {
    this.primary = primary;
    this.fallback = fallback == null ? new MemoryStreamBackend() : fallback;
  }

  /** Returns the fallback alone when no primary exists. */
  public static StreamBackend of(StreamBackend primary, StreamBackend fallback) {
    StreamBackend resolvedFallback = fallback == null ? new MemoryStreamBackend() : fallback;
    if (primary == null) {
      return resolvedFallback;
    }
    return new FailoverStreamBackend(primary, resolvedFallback);
  }

  @Override
  public void push(String taskId, String payload) {
    if (usesFallback()) {
      fallback.push(taskId, payload);
      return;
    }
    try {
      primary.push(taskId, payload);
    } catch (RuntimeException error) {
      markPrimaryFailed();
      fallback.push(taskId, payload);
    }
  }

  @Override
  public PullResult pull(String taskId, String lastId, int count, Duration block) {
    if (usesFallback()) {
      return fallback.pull(taskId, lastId, count, block);
    }
    try {
      return primary.pull(taskId, lastId, count, block);
    } catch (RuntimeException error) {
      markPrimaryFailed();
      return fallback.pull(taskId, lastId, count, block);
    }
  }

  @Override
  public void ack(List<String> messageIds) {
    if (usesFallback()) {
      fallback.ack(messageIds);
      return;
    }
    try {
      primary.ack(messageIds);
    } catch (RuntimeException error) {
      markPrimaryFailed();
      fallback.ack(messageIds);
    }
  }

  @Override
  public void deleteTask(String taskId) {
    List<RuntimeException> failures = new ArrayList<>();
    try {
      primary.deleteTask(taskId);
    } catch (RuntimeException error) {
      markPrimaryFailed();
      failures.add(error);
    }
    try {
      fallback.deleteTask(taskId);
    } catch (RuntimeException error) {
      failures.add(error);
    }
    if (failures.isEmpty()) {
      return;
    }
    StoreUnavailableException combined =
        new StoreUnavailableException("cannot delete the assistant stream", failures.get(0));
    for (int index = 1; index < failures.size(); index++) {
      combined.addSuppressed(failures.get(index));
    }
    throw combined;
  }

  @Override
  public boolean acquire(String taskId, String token, Duration ttl) {
    if (usesFallback()) {
      return fallback.acquire(taskId, token, ttl);
    }
    try {
      return primary.acquire(taskId, token, ttl);
    } catch (RuntimeException error) {
      markPrimaryFailed();
      return fallback.acquire(taskId, token, ttl);
    }
  }

  @Override
  public boolean renew(String taskId, String token, Duration ttl) {
    if (usesFallback()) {
      return fallback.renew(taskId, token, ttl);
    }
    try {
      return primary.renew(taskId, token, ttl);
    } catch (RuntimeException error) {
      markPrimaryFailed();
      return fallback.renew(taskId, token, ttl);
    }
  }

  @Override
  public boolean release(String taskId, String token) {
    if (usesFallback()) {
      return fallback.release(taskId, token);
    }
    try {
      return primary.release(taskId, token);
    } catch (RuntimeException error) {
      markPrimaryFailed();
      return fallback.release(taskId, token);
    }
  }

  private boolean usesFallback() {
    return failed.get() || primary == null;
  }

  private void markPrimaryFailed() {
    failed.set(true);
  }
}
