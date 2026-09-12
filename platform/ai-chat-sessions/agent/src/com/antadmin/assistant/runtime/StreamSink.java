package com.antadmin.assistant.runtime;

import com.antadmin.assistant.protocol.Frame;
import com.antadmin.assistant.protocol.ProtocolCodec;
import com.antadmin.assistant.transport.StreamStore;
import java.util.Objects;

/**
 * Pushes every frame to the replayable stream store as one ADK event line. The whole task shares one
 * invocation id, so the client can group the frames of one run.
 */
public final class StreamSink implements Sink {

  private final StreamStore store;
  private final String taskId;
  private final String invocationId;

  public StreamSink(StreamStore store, String taskId) {
    this(store, taskId, ProtocolCodec.newAdkEventFrame(com.antadmin.assistant.protocol.Frames.start())
        .invocationId());
  }

  public StreamSink(StreamStore store, String taskId, String invocationId) {
    this.store = Objects.requireNonNull(store, "store");
    this.taskId = Objects.requireNonNull(taskId, "taskId");
    this.invocationId = Objects.requireNonNull(invocationId, "invocationId");
  }

  public String taskId() {
    return taskId;
  }

  public String invocationId() {
    return invocationId;
  }

  @Override
  public void accept(Frame frame) {
    store.push(taskId, ProtocolCodec.marshalAdkEventFrame(frame, invocationId));
  }
}
