package com.antadmin.assistant.protocol;

/** Common contract of every frame payload variant. */
public interface Payload {

  /** Throws {@link ProtocolException} when the payload breaks the wire contract. */
  void validate();
}
