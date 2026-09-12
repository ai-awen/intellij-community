package com.antadmin.assistant.protocol;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Writes one validated ADK event as one JSON line. Every frame of the same encoder shares one
 * invocation id, exactly like the Go encoder.
 */
public final class StreamEncoder implements AutoCloseable {

  private final OutputStream writer;
  private final String invocationId;
  private final Object lock = new Object();

  public StreamEncoder(OutputStream writer) {
    this.writer = Objects.requireNonNull(writer, "protocol stream writer is nil");
    this.invocationId = ProtocolCodec.newAdkInvocationId();
  }

  public String invocationId() {
    return invocationId;
  }

  public void encode(Frame frame) throws IOException {
    byte[] payload =
        (ProtocolCodec.marshalAdkEventFrame(frame, invocationId) + '\n')
            .getBytes(StandardCharsets.UTF_8);
    synchronized (lock) {
      writer.write(payload);
      writer.flush();
    }
  }

  @Override
  public void close() throws IOException {
    synchronized (lock) {
      writer.flush();
    }
  }
}
