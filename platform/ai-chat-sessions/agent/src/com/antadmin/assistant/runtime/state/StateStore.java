package com.antadmin.assistant.runtime.state;

import java.util.Optional;

/** Stores one snapshot per task. The host picks the durability. */
public interface StateStore {

  Optional<TaskSnapshot> get(String taskId);

  void set(TaskSnapshot snapshot);

  void remove(String taskId);
}
