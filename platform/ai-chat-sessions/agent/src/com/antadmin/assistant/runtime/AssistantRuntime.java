package com.antadmin.assistant.runtime;

/** Runs one assistant task and emits every protocol frame to the sink. */
public interface AssistantRuntime {

  /**
   * Runs one request to completion. The runtime emits the render frame, the content frames and the
   * final control frame.
   */
  void run(RunRequest request, Sink sink);
}
