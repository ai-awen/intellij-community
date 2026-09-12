package com.antadmin.assistant.transport;

import java.time.Duration;

/** Tuning of {@link Puller}. A non-positive value keeps the default. */
public record PullerOptions(
    Duration pullTimeout,
    int pullCount,
    Duration leaseTtl,
    Duration leaseRenewInterval,
    Duration leaseWaitInterval,
    Duration leaseReleaseWait) {

  public static final Duration DEFAULT_PULL_TIMEOUT = Duration.ofSeconds(2);
  public static final int DEFAULT_PULL_COUNT = 100;
  public static final Duration DEFAULT_LEASE_TTL = Duration.ofSeconds(10);
  public static final Duration DEFAULT_LEASE_RENEW_INTERVAL = Duration.ofSeconds(3);
  public static final Duration DEFAULT_LEASE_WAIT_INTERVAL = Duration.ofMillis(50);
  public static final Duration DEFAULT_LEASE_RELEASE_WAIT = Duration.ofSeconds(2);

  public static PullerOptions defaults() {
    return new PullerOptions(
        DEFAULT_PULL_TIMEOUT,
        DEFAULT_PULL_COUNT,
        DEFAULT_LEASE_TTL,
        DEFAULT_LEASE_RENEW_INTERVAL,
        DEFAULT_LEASE_WAIT_INTERVAL,
        DEFAULT_LEASE_RELEASE_WAIT);
  }

  /** Replaces every unset value with the default. */
  public PullerOptions normalized() {
    return new PullerOptions(
        positive(pullTimeout, DEFAULT_PULL_TIMEOUT),
        pullCount > 0 ? pullCount : DEFAULT_PULL_COUNT,
        positive(leaseTtl, DEFAULT_LEASE_TTL),
        positive(leaseRenewInterval, DEFAULT_LEASE_RENEW_INTERVAL),
        positive(leaseWaitInterval, DEFAULT_LEASE_WAIT_INTERVAL),
        positive(leaseReleaseWait, DEFAULT_LEASE_RELEASE_WAIT));
  }

  private static Duration positive(Duration value, Duration fallback) {
    return value == null || value.isZero() || value.isNegative() ? fallback : value;
  }
}
