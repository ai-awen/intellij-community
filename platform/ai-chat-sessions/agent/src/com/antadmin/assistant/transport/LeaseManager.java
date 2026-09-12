package com.antadmin.assistant.transport;

import java.time.Duration;

/** Stops two pull consumers of one task from acknowledging the same records. */
public interface LeaseManager {

  boolean acquire(String taskId, String token, Duration ttl);

  boolean renew(String taskId, String token, Duration ttl);

  boolean release(String taskId, String token);
}
