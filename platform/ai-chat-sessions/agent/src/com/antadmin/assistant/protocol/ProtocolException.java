package com.antadmin.assistant.protocol;

/** Signals one invalid protocol frame or payload. It mirrors the Go sentinel errors. */
public class ProtocolException extends RuntimeException {

  public ProtocolException(String message) {
    super(message);
  }

  public ProtocolException(String message, Throwable cause) {
    super(message, cause);
  }

  public static ProtocolException invalidHeaderName(String name) {
    return new ProtocolException("invalid protocol header name: " + name);
  }

  public static ProtocolException invalidProcessControl(String value) {
    return new ProtocolException("invalid process control: " + value);
  }

  public static ProtocolException invalidRenderScene(String value) {
    return new ProtocolException("invalid render scene: " + value);
  }

  public static ProtocolException invalidContentType(String value) {
    return new ProtocolException("invalid content type: " + value);
  }

  public static ProtocolException invalidContentStatus(String value) {
    return new ProtocolException("invalid content status: " + value);
  }

  public static ProtocolException invalidLoadingId() {
    return new ProtocolException("invalid loading id");
  }

  public static ProtocolException invalidLoadingType() {
    return new ProtocolException("invalid loading type");
  }

  public static ProtocolException invalidLoadingStatus(String value) {
    return new ProtocolException("invalid loading status: " + value);
  }

  public static ProtocolException invalidUsageScope(String value) {
    return new ProtocolException("invalid usage scope: " + value);
  }

  public static ProtocolException invalidUsageStatus(String value) {
    return new ProtocolException("invalid usage status: " + value);
  }

  public static ProtocolException invalidUsageValue() {
    return new ProtocolException("invalid usage value");
  }

  public static ProtocolException invalidContextCheckpoint() {
    return new ProtocolException("invalid context checkpoint");
  }

  public static ProtocolException missingPayload() {
    return new ProtocolException("missing protocol payload");
  }

  public static ProtocolException invalidPayloadShape() {
    return new ProtocolException("invalid protocol payload shape");
  }

  public static ProtocolException unsupportedDirective(String name) {
    return new ProtocolException("unsupported protocol directive: " + name);
  }

  public static ProtocolException invalidSystemNamespace() {
    return new ProtocolException("invalid system namespace");
  }

  public static ProtocolException invalidAssistantErrorCode(String code) {
    return new ProtocolException("invalid assistant error code: " + code);
  }

  public static ProtocolException missingAssistantErrorMessage() {
    return new ProtocolException("missing assistant error message");
  }

  public static ProtocolException invalidAdkEvent() {
    return new ProtocolException("invalid ADK event");
  }
}
