package com.antadmin.assistant.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class PullerTest {

  @Test
  void aSecondPullerCannotHoldTheLeaseOfTheSameTask() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    Puller puller = new Puller(backend, backend);
    try (TaskLease first = puller.holdTaskLease("task-a", () -> true, () -> {})) {
      assertTrue(first.acquired());
      try (TaskLease second = puller.holdTaskLease("task-a", () -> false, () -> {})) {
        assertFalse(second.acquired());
      }
    }
    try (TaskLease third = puller.holdTaskLease("task-a", () -> true, () -> {})) {
      assertTrue(third.acquired());
    }
  }

  @Test
  void theDefaultTimeoutAndCountApplyWhenTheCallerPassesNone() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    Puller puller = new Puller(backend, backend);
    backend.push("task-a", "one");
    StreamStore.PullResult result = puller.pull("task-a", StreamRecords.INITIAL_LAST_ID, 0, null);
    assertEquals(1, result.envelopes().size());
  }

  @Test
  void aBackendWithoutALeaseManagerAlwaysGrantsTheLease() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    Puller puller = new Puller(backend, null);
    try (TaskLease lease = puller.holdTaskLease("task-a", () -> true, () -> {})) {
      assertTrue(lease.acquired());
    }
  }
}
