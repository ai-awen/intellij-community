package com.antadmin.assistant.transport;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Provides replayable stream reads and task-scoped consumer leasing. The backend stays owned by the
 * host, so a caller can pick Redis, memory or another durable transport.
 */
public final class Puller {

  private static final SecureRandom RANDOM = new SecureRandom();

  private static final ScheduledExecutorService RENEWALS =
      Executors.newScheduledThreadPool(
          1,
          runnable -> {
            Thread thread = new Thread(runnable, "assistant-lease-renewal");
            thread.setDaemon(true);
            return thread;
          });

  private final StreamStore store;
  private final LeaseManager leaseManager;
  private final PullerOptions options;

  public Puller(StreamStore store, LeaseManager leaseManager) {
    this(store, leaseManager, PullerOptions.defaults());
  }

  public Puller(StreamStore store, LeaseManager leaseManager, PullerOptions options) {
    this.store = store;
    this.leaseManager = leaseManager;
    this.options = (options == null ? PullerOptions.defaults() : options).normalized();
  }

  public StreamStore.PullResult pull(String taskId, String lastId, int count, Duration timeout) {
    if (store == null) {
      throw new StoreUnavailableException();
    }
    Duration resolvedTimeout =
        timeout == null || timeout.isZero() || timeout.isNegative() ? options.pullTimeout() : timeout;
    int resolvedCount = count > 0 ? count : options.pullCount();
    return store.pull(taskId, lastId, resolvedCount, resolvedTimeout);
  }

  public void ack(List<String> messageIds) {
    if (store == null) {
      throw new StoreUnavailableException();
    }
    store.ack(messageIds);
  }

  /**
   * Acquires one task lease, then renews it until the caller closes the returned handle.
   *
   * @param active reports whether the caller still waits for the lease
   * @param onLeaseLost runs once when a renewal reports the loss of ownership
   */
  public TaskLease holdTaskLease(String taskId, BooleanSupplier active, Runnable onLeaseLost) {
    if (leaseManager == null) {
      return TaskLease.granted();
    }
    String resolvedTaskId = Objects.requireNonNull(taskId, "taskId is required").trim();
    if (resolvedTaskId.isEmpty()) {
      throw new IllegalArgumentException("taskId is required");
    }
    String token = newLeaseToken();
    while (!leaseManager.acquire(resolvedTaskId, token, options.leaseTtl())) {
      if (active != null && !active.getAsBoolean()) {
        return notAcquired();
      }
      try {
        Thread.sleep(options.leaseWaitInterval().toMillis());
      } catch (InterruptedException error) {
        Thread.currentThread().interrupt();
        return notAcquired();
      }
    }
    return new RenewingLease(resolvedTaskId, token, onLeaseLost);
  }

  private static TaskLease notAcquired() {
    return new TaskLease() {
      @Override
      public boolean acquired() {
        return false;
      }

      @Override
      public void close() {
        // Nothing was acquired, so nothing needs a release.
      }
    };
  }

  private static String newLeaseToken() {
    byte[] buffer = new byte[16];
    RANDOM.nextBytes(buffer);
    return HexFormat.of().formatHex(buffer);
  }

  private final class RenewingLease implements TaskLease {

    private final String taskId;
    private final String token;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean lostReported = new AtomicBoolean();
    private final ScheduledFuture<?> renewal;

    private RenewingLease(String taskId, String token, Runnable onLeaseLost) {
      this.taskId = taskId;
      this.token = token;
      long interval = options.leaseRenewInterval().toMillis();
      this.renewal =
          RENEWALS.scheduleAtFixedRate(
              () -> renewOnce(onLeaseLost), interval, interval, TimeUnit.MILLISECONDS);
    }

    private void renewOnce(Runnable onLeaseLost) {
      if (closed.get()) {
        return;
      }
      boolean renewed;
      try {
        renewed = leaseManager.renew(taskId, token, options.leaseTtl());
      } catch (RuntimeException error) {
        return;
      }
      if (renewed) {
        return;
      }
      if (lostReported.compareAndSet(false, true) && onLeaseLost != null) {
        onLeaseLost.run();
      }
      renewal.cancel(false);
    }

    @Override
    public boolean acquired() {
      return true;
    }

    @Override
    public void close() {
      if (!closed.compareAndSet(false, true)) {
        return;
      }
      renewal.cancel(false);
      try {
        leaseManager.release(taskId, token);
      } catch (RuntimeException error) {
        // The lease expires on its own, so a failed release stays harmless.
      }
    }
  }
}
