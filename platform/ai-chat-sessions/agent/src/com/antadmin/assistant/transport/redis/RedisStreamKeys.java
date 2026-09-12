package com.antadmin.assistant.transport.redis;

/** Redis keyspace of the assistant stream. Every value matches the Go server constants. */
public final class RedisStreamKeys {

  /** Single stream that holds the records of every task. */
  public static final String STREAM_KEY = "app:assistant_tasks";

  /** Field that carries the owning task id of one record. */
  public static final String FIELD_TASK_ID = "task_id";

  /** Field that carries the NDJSON payload of one record. */
  public static final String FIELD_PAYLOAD = "data";

  /** Prefix of the per-task pull lease key. */
  public static final String LEASE_PREFIX = "assistant:stream:lease:";

  /** Batch size of the delete scan. */
  public static final int DELETE_BATCH = 500;

  private RedisStreamKeys() {}

  public static String leaseKey(String taskId) {
    return LEASE_PREFIX + (taskId == null ? "" : taskId.trim());
  }
}
