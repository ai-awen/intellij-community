package com.antadmin.assistant.runtime.spi;

import com.antadmin.assistant.runtime.RunRequest;

/** Guards one request before the runtime starts a task. */
public interface Authorization {

  /** Throws when the caller must not run the request. */
  void authorize(RunRequest request);

  /** Permits every request. Use it only in a test or a single-tenant tool. */
  static Authorization permitAll() {
    return request -> {};
  }
}
