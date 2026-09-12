package com.antadmin.assistant.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class MemoryStreamBackendTest {

  @Test
  void pullOnlyReturnsTheRecordsOfTheTaskButTheCursorAdvancesOverEveryRecord() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    backend.push("task-a", "{\"a\":1}");
    backend.push("task-b", "{\"b\":1}");
    backend.push("task-a", "{\"a\":2}");

    StreamStore.PullResult result =
        backend.pull("task-a", StreamRecords.INITIAL_LAST_ID, 100, Duration.ZERO);
    assertEquals(2, result.envelopes().size());
    assertEquals("3-0", result.nextId());
    assertEquals("{\"a\":1}\n", result.envelopes().get(0).payload());
  }

  @Test
  void everyPayloadEndsWithTheRecordSeparator() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    backend.push("task-a", "line\n");
    backend.push("task-a", "line");
    StreamStore.PullResult result =
        backend.pull("task-a", StreamRecords.INITIAL_LAST_ID, 100, Duration.ZERO);
    assertEquals("line\n", result.envelopes().get(0).payload());
    assertEquals("line\n", result.envelopes().get(1).payload());
  }

  @Test
  void aResumeWithTheLastCursorReplaysOnlyTheNewRecords() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    backend.push("task-a", "one");
    StreamStore.PullResult first =
        backend.pull("task-a", StreamRecords.INITIAL_LAST_ID, 100, Duration.ZERO);
    backend.push("task-a", "two");
    StreamStore.PullResult second = backend.pull("task-a", first.nextId(), 100, Duration.ZERO);
    assertEquals(1, second.envelopes().size());
    assertEquals("two\n", second.envelopes().get(0).payload());
  }

  @Test
  void ackRemovesOnlyTheNamedRecords() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    backend.push("task-a", "one");
    backend.push("task-a", "two");
    StreamStore.PullResult before =
        backend.pull("task-a", StreamRecords.INITIAL_LAST_ID, 100, Duration.ZERO);
    backend.ack(List.of(before.envelopes().get(0).lastId()));
    StreamStore.PullResult after =
        backend.pull("task-a", StreamRecords.INITIAL_LAST_ID, 100, Duration.ZERO);
    assertEquals(1, after.envelopes().size());
    assertEquals("two\n", after.envelopes().get(0).payload());
  }

  @Test
  void deleteTaskDropsTheRecordsAndTheLease() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    backend.push("task-a", "one");
    backend.push("task-b", "two");
    assertTrue(backend.acquire("task-a", "token-1", Duration.ofSeconds(10)));
    backend.deleteTask("task-a");
    assertTrue(
        backend
            .pull("task-a", StreamRecords.INITIAL_LAST_ID, 100, Duration.ZERO)
            .envelopes()
            .isEmpty());
    assertFalse(
        backend
            .pull("task-b", StreamRecords.INITIAL_LAST_ID, 100, Duration.ZERO)
            .envelopes()
            .isEmpty());
    assertTrue(backend.acquire("task-a", "token-2", Duration.ofSeconds(10)));
  }

  @Test
  void onlyOneConsumerHoldsTheLeaseOfOneTask() {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    assertTrue(backend.acquire("task-a", "token-1", Duration.ofSeconds(10)));
    assertFalse(backend.acquire("task-a", "token-2", Duration.ofSeconds(10)));
    assertFalse(backend.renew("task-a", "token-2", Duration.ofSeconds(10)));
    assertTrue(backend.renew("task-a", "token-1", Duration.ofSeconds(10)));
    assertFalse(backend.release("task-a", "token-2"));
    assertTrue(backend.release("task-a", "token-1"));
    assertTrue(backend.acquire("task-a", "token-2", Duration.ofSeconds(10)));
  }

  @Test
  void aBlockingPullReturnsAsSoonAsARecordArrives() throws Exception {
    MemoryStreamBackend backend = new MemoryStreamBackend();
    Thread writer =
        new Thread(
            () -> {
              try {
                Thread.sleep(60);
              } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
              }
              backend.push("task-a", "late");
            });
    writer.start();
    StreamStore.PullResult result =
        backend.pull("task-a", StreamRecords.INITIAL_LAST_ID, 100, Duration.ofSeconds(2));
    writer.join();
    assertEquals(1, result.envelopes().size());
  }
}
