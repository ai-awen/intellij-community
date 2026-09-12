package com.antadmin.assistant.transport;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** In-memory stream backend. It serves the tests and every run without Redis. */
public final class MemoryStreamBackend implements StreamBackend {

  private final Object lock = new Object();
  private final List<Record> messages = new ArrayList<>();
  private final Map<String, Lease> leases = new HashMap<>();
  private long nextId;

  private record Record(String id, String taskId, String payload) {}

  private record Lease(String token, long expiresAtMillis) {}

  @Override
  public void push(String taskId, String payload) {
    String resolved = StreamRecords.requireTaskId(taskId);
    synchronized (lock) {
      nextId += 1;
      messages.add(new Record(nextId + "-0", resolved, StreamRecords.ensureSegment(payload)));
      if (messages.size() > StreamRecords.MAX_LENGTH) {
        messages.subList(0, messages.size() - StreamRecords.MAX_LENGTH).clear();
      }
    }
  }

  @Override
  public PullResult pull(String taskId, String lastId, int count, Duration block) {
    String resolvedTask = StreamRecords.requireTaskId(taskId);
    String cursor = StreamRecords.normalizeLastId(lastId);
    int resolvedCount = StreamRecords.normalizeCount(count);
    long deadline =
        System.currentTimeMillis()
            + (block == null || block.isNegative() ? 0 : block.toMillis());
    while (true) {
      PullResult result = pullOnce(resolvedTask, cursor, resolvedCount);
      if (!result.envelopes().isEmpty() || System.currentTimeMillis() >= deadline) {
        return result;
      }
      try {
        Thread.sleep(25);
      } catch (InterruptedException error) {
        Thread.currentThread().interrupt();
        return new PullResult(List.of(), cursor);
      }
    }
  }

  private PullResult pullOnce(String taskId, String lastId, int count) {
    synchronized (lock) {
      long threshold =
          StreamRecords.TAIL_LAST_ID.equals(lastId) ? nextId : StreamRecords.idNumber(lastId);
      String nextCursor = lastId;
      List<Envelope> envelopes = new ArrayList<>(count);
      for (Record record : messages) {
        if (StreamRecords.idNumber(record.id()) <= threshold) {
          continue;
        }
        nextCursor = record.id();
        if (!record.taskId().equals(taskId)) {
          continue;
        }
        envelopes.add(new Envelope(record.id(), record.payload()));
        if (envelopes.size() >= count) {
          break;
        }
      }
      return new PullResult(envelopes, nextCursor);
    }
  }

  @Override
  public void ack(List<String> messageIds) {
    List<String> trimmed = StreamRecords.normalizeIds(messageIds);
    if (trimmed.isEmpty()) {
      return;
    }
    Set<String> remove = new HashSet<>(trimmed);
    synchronized (lock) {
      messages.removeIf(record -> remove.contains(record.id()));
    }
  }

  @Override
  public void deleteTask(String taskId) {
    String resolved = StreamRecords.requireTaskId(taskId);
    synchronized (lock) {
      messages.removeIf(record -> record.taskId().equals(resolved));
      leases.remove(resolved);
    }
  }

  @Override
  public boolean acquire(String taskId, String token, Duration ttl) {
    synchronized (lock) {
      long now = System.currentTimeMillis();
      Lease lease = leases.get(taskId);
      if (lease != null && lease.expiresAtMillis() > now) {
        return false;
      }
      leases.put(taskId, new Lease(token, now + ttl.toMillis()));
      return true;
    }
  }

  @Override
  public boolean renew(String taskId, String token, Duration ttl) {
    synchronized (lock) {
      Lease lease = leases.get(taskId);
      if (lease == null || !lease.token().equals(token)) {
        return false;
      }
      leases.put(taskId, new Lease(token, System.currentTimeMillis() + ttl.toMillis()));
      return true;
    }
  }

  @Override
  public boolean release(String taskId, String token) {
    synchronized (lock) {
      Lease lease = leases.get(taskId);
      if (lease == null || !lease.token().equals(token)) {
        return false;
      }
      leases.remove(taskId);
      return true;
    }
  }
}
