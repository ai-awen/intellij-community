package com.antadmin.assistant.transport;

/** Signals that the assistant stream store cannot serve the request. */
public class StoreUnavailableException extends RuntimeException {

  public StoreUnavailableException() {
    super("assistant stream store unavailable");
  }

  public StoreUnavailableException(String message) {
    super(message);
  }

  public StoreUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
