package com.antadmin.assistant.runtime.state;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe in-memory snapshot store. */
public final class MemoryStateStore implements StateStore {

  private final Map<String, TaskSnapshot> snapshots = new ConcurrentHashMap<>();

  @Override
  public Optional<TaskSnapshot> get(String taskId) {
    if (taskId == null || taskId.isBlank()) {
      return Optional.empty();
    }
    return Optional.ofNullable(snapshots.get(taskId));
  }

  @Override
  public void set(TaskSnapshot snapshot) {
    if (snapshot == null || snapshot.taskId() == null || snapshot.taskId().isBlank()) {
      return;
    }
    snapshots.put(snapshot.taskId(), snapshot);
  }

  @Override
  public void remove(String taskId) {
    if (taskId == null) {
      return;
    }
    snapshots.remove(taskId);
  }
}
