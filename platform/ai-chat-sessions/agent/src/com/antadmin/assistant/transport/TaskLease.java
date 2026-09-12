package com.antadmin.assistant.transport;

/** Handle of one held task lease. Closing it releases the lease and stops the renewal. */
public interface TaskLease extends AutoCloseable {

  /** Returns true when the caller owns the lease. */
  boolean acquired();

  @Override
  void close();

  /** Lease of a backend without a lease manager. It always reports ownership. */
  static TaskLease granted() {
    return new TaskLease() {
      @Override
      public boolean acquired() {
        return true;
      }

      @Override
      public void close() {
        // The backend holds no lease, so there is nothing to release.
      }
    };
  }
}
