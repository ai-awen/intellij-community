package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** JSON codec of the assistant protocol. It also builds the ADK event wrapper. */
public final class ProtocolCodec {

  private static final ObjectMapper MAPPER = newMapper();

  private static ObjectMapper newMapper() {
    ObjectMapper mapper =
        new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.ALWAYS)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    mapper.getFactory().setCharacterEscapes(new HtmlSafeEscapes());
    return mapper;
  }

  private static final AtomicLong IDENTIFIER_SEQUENCE = new AtomicLong();

  private ProtocolCodec() {}

  /** Returns the shared mapper. Callers must not reconfigure it. */
  public static ObjectMapper mapper() {
    return MAPPER;
  }

  public static String marshal(Frame frame) {
    try {
      return MAPPER.writeValueAsString(frame);
    } catch (JsonProcessingException error) {
      throw new ProtocolException("cannot encode protocol frame", error);
    }
  }

  public static Frame unmarshal(String data) {
    try {
      return MAPPER.readValue(data, Frame.class);
    } catch (JsonProcessingException error) {
      if (error.getCause() instanceof ProtocolException protocolError) {
        throw protocolError;
      }
      throw new ProtocolException("cannot decode protocol frame", error);
    }
  }

  /** Embeds one render frame in an ADK-compatible event and encodes it. */
  public static String marshalAdkEventFrame(Frame frame) {
    return marshalAdkEventFrame(frame, "");
  }

  /** Embeds one render frame, then binds the event to one agent invocation. */
  public static String marshalAdkEventFrame(Frame frame, String invocationId) {
    frame.validate();
    try {
      return MAPPER.writeValueAsString(newAdkEventFrame(frame, invocationId));
    } catch (JsonProcessingException error) {
      throw new ProtocolException("cannot encode ADK event frame", error);
    }
  }

  public static AdkEvent newAdkEventFrame(Frame frame) {
    return newAdkEventFrame(frame, "");
  }

  static AdkEvent newAdkEventFrame(Frame frame, String invocationId) {
    String resolved = invocationId == null ? "" : invocationId.trim();
    if (resolved.isEmpty()) {
      resolved = newAdkInvocationId();
    }
    Map<String, Object> customMetadata = new LinkedHashMap<>();
    customMetadata.put(ProtocolConstants.ADK_CUSTOM_METADATA_ASSISTANT_FRAME, frame);
    AdkEventActions actions =
        new AdkEventActions(
            new LinkedHashMap<>(),
            new LinkedHashMap<>(),
            new LinkedHashMap<>(),
            adkToolConfirmations(frame));
    return new AdkEvent(
        adkEventId(frame), resolved, "assistant", actions, customMetadata, System.currentTimeMillis());
  }

  /**
   * Strictly decodes one ADK event that carries {@code assistantFrame}. It accepts only complete
   * actions, a stable id, an invocation id and a bounded timestamp.
   */
  public static AdkEvent unmarshalAdkEvent(String data) {
    AdkEvent event;
    try {
      event = MAPPER.readValue(data, AdkEvent.class);
    } catch (JsonProcessingException error) {
      throw new ProtocolException("cannot decode ADK event", error);
    }
    if (isBlank(event.id()) || isBlank(event.invocationId()) || event.timestamp() <= 0) {
      throw ProtocolException.invalidAdkEvent();
    }
    AdkEventActions actions = event.actions();
    if (actions == null
        || actions.stateDelta() == null
        || actions.artifactDelta() == null
        || actions.requestedAuthConfigs() == null
        || actions.requestedToolConfirmations() == null) {
      throw ProtocolException.invalidAdkEvent();
    }
    if (event.customMetadata() == null
        || !event.customMetadata().containsKey(ProtocolConstants.ADK_CUSTOM_METADATA_ASSISTANT_FRAME)) {
      throw ProtocolException.invalidAdkEvent();
    }
    return event;
  }

  /** Extracts the embedded render frame of one decoded ADK event. */
  public static Frame assistantFrame(AdkEvent event) {
    Object raw = event.customMetadata().get(ProtocolConstants.ADK_CUSTOM_METADATA_ASSISTANT_FRAME);
    if (raw == null) {
      throw ProtocolException.invalidAdkEvent();
    }
    return MAPPER.convertValue(raw, Frame.class);
  }

  static String marshalContentEx(Object value) {
    try {
      return MAPPER.writeValueAsString(value);
    } catch (JsonProcessingException error) {
      throw new ProtocolException("cannot encode content ex", error);
    }
  }

  static <T> T unmarshalContentEx(String ex, Class<T> type) {
    try {
      return MAPPER.readValue(ex, type);
    } catch (JsonProcessingException error) {
      throw new ProtocolException("cannot decode content ex", error);
    }
  }

  private static Map<String, AdkToolConfirmation> adkToolConfirmations(Frame frame) {
    Map<String, AdkToolConfirmation> confirmations = new LinkedHashMap<>();
    ToolApprovalRecord record;
    try {
      record = Frames.toolApprovalFromFrame(frame);
    } catch (ProtocolException error) {
      return confirmations;
    }
    if (record == null || !ProtocolConstants.TOOL_APPROVAL_STATUS_PENDING.equals(record.status())) {
      return confirmations;
    }
    String key = record.toolCallId() == null ? "" : record.toolCallId().trim();
    if (key.isEmpty()) {
      return confirmations;
    }
    confirmations.put(key, new AdkToolConfirmation(record.hint(), false, record.args()));
    return confirmations;
  }

  private static String adkEventId(Frame frame) {
    String base = "assistant-event-frame";
    ContentPayload content = frame.content();
    LoadingPayload loading = frame.loading();
    if (content != null && !isBlank(content.id())) {
      base = "assistant-event-" + sanitizeId(content.id());
    } else if (loading != null && !isBlank(loading.id())) {
      base = "assistant-event-" + sanitizeId(loading.id());
    } else if (!isBlank(frame.header().name())) {
      base = "assistant-event-" + sanitizeId(frame.header().name());
    }
    return base + '-' + System.nanoTime() + '-' + IDENTIFIER_SEQUENCE.incrementAndGet();
  }

  static String newAdkInvocationId() {
    return "assistant-invocation-" + System.nanoTime() + '-' + IDENTIFIER_SEQUENCE.incrementAndGet();
  }

  private static String sanitizeId(String value) {
    String trimmed = value == null ? "" : value.trim();
    if (trimmed.isEmpty()) {
      return "frame";
    }
    StringBuilder builder = new StringBuilder(trimmed.length());
    for (int index = 0; index < trimmed.length(); index++) {
      char character = trimmed.charAt(index);
      boolean allowed =
          (character >= 'a' && character <= 'z')
              || (character >= 'A' && character <= 'Z')
              || (character >= '0' && character <= '9')
              || character == '-'
              || character == '_';
      if (allowed) {
        builder.append(character);
      }
    }
    return builder.isEmpty() ? "frame" : builder.toString();
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
