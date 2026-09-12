package com.antadmin.assistant.runtime;

import com.antadmin.assistant.protocol.Frame;

/** Receives every protocol frame of one task in order. */
public interface Sink {

  void accept(Frame frame);

  /** Emits every frame of the list in order. */
  default void acceptAll(Iterable<Frame> frames) {
    for (Frame frame : frames) {
      accept(frame);
    }
  }
}
