package com.antadmin.assistant.protocol;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;
import java.util.Objects;

/**
 * One assistant render frame. The wire shape is always {@code {"header":{...},"payload":{...}}}, and
 * the header name selects the payload variant.
 */
@JsonSerialize(using = Frame.FrameSerializer.class)
@JsonDeserialize(using = Frame.FrameDeserializer.class)
public final class Frame {

  private final Header header;
  private final Payload payload;

  public Frame(Header header, Payload payload) {
    this.header = Objects.requireNonNull(header, "header");
    this.payload = payload;
  }

  public Header header() {
    return header;
  }

  public Payload payload() {
    return payload;
  }

  public ControlPayload control() {
    return payload instanceof ControlPayload value ? value : null;
  }

  public RenderPayload render() {
    return payload instanceof RenderPayload value ? value : null;
  }

  public ContentPayload content() {
    return payload instanceof ContentPayload value ? value : null;
  }

  public LoadingPayload loading() {
    return payload instanceof LoadingPayload value ? value : null;
  }

  public UsagePayload usage() {
    return payload instanceof UsagePayload value ? value : null;
  }

  public ContextCheckpointPayload contextCheckpoint() {
    return payload instanceof ContextCheckpointPayload value ? value : null;
  }

  public ErrorPayload error() {
    return payload instanceof ErrorPayload value ? value : null;
  }

  /** Throws {@link ProtocolException} when the header and the payload do not agree. */
  public void validate() {
    String name = header.name() == null ? "" : header.name();
    switch (name) {
      case ProtocolConstants.DIRECTIVE_CONTROL -> requirePayload(ControlPayload.class);
      case ProtocolConstants.DIRECTIVE_RENDER -> requirePayload(RenderPayload.class);
      case ProtocolConstants.DIRECTIVE_CONTENT -> requirePayload(ContentPayload.class);
      case ProtocolConstants.DIRECTIVE_LOADING -> requirePayload(LoadingPayload.class);
      case ProtocolConstants.DIRECTIVE_USAGE -> requirePayload(UsagePayload.class);
      case ProtocolConstants.DIRECTIVE_CONTEXT_CHECKPOINT ->
          requirePayload(ContextCheckpointPayload.class);
      case ProtocolConstants.DIRECTIVE_ERROR -> {
        if (!ProtocolConstants.NAMESPACE_SYSTEM.equals(header.nameSpace())) {
          throw ProtocolException.invalidSystemNamespace();
        }
        requirePayload(ErrorPayload.class);
      }
      default -> throw ProtocolException.invalidHeaderName(name);
    }
  }

  private void requirePayload(Class<? extends Payload> expected) {
    if (payload == null || !expected.isInstance(payload)) {
      throw ProtocolException.missingPayload();
    }
    payload.validate();
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    return other instanceof Frame frame
        && header.equals(frame.header)
        && Objects.equals(payload, frame.payload);
  }

  @Override
  public int hashCode() {
    return Objects.hash(header, payload);
  }

  @Override
  public String toString() {
    return "Frame[header=" + header + ", payload=" + payload + ']';
  }

  /** Writes the header and the payload variant. It validates first, like the Go marshaller. */
  public static final class FrameSerializer extends StdSerializer<Frame> {

    public FrameSerializer() {
      super(Frame.class);
    }

    @Override
    public void serialize(Frame value, JsonGenerator generator, SerializerProvider provider)
        throws IOException {
      value.validate();
      generator.writeStartObject();
      generator.writeFieldName("header");
      provider.defaultSerializeValue(value.header(), generator);
      generator.writeFieldName("payload");
      provider.defaultSerializeValue(value.payload(), generator);
      generator.writeEndObject();
    }
  }

  /** Reads the header, dispatches the payload variant, then validates. */
  public static final class FrameDeserializer extends StdDeserializer<Frame> {

    public FrameDeserializer() {
      super(Frame.class);
    }

    @Override
    public Frame deserialize(JsonParser parser, DeserializationContext context) throws IOException {
      ObjectMapper mapper = (ObjectMapper) parser.getCodec();
      JsonNode root = mapper.readTree(parser);
      JsonNode headerNode = root.get("header");
      Header header =
          headerNode == null ? Header.of("") : mapper.treeToValue(headerNode, Header.class);
      JsonNode payloadNode = root.get("payload");
      if (payloadNode == null || payloadNode.isNull()) {
        throw ProtocolException.missingPayload();
      }
      String name = header.name() == null ? "" : header.name();
      Payload payload =
          switch (name) {
            case ProtocolConstants.DIRECTIVE_CONTROL ->
                mapper.treeToValue(payloadNode, ControlPayload.class);
            case ProtocolConstants.DIRECTIVE_RENDER ->
                mapper.treeToValue(payloadNode, RenderPayload.class);
            case ProtocolConstants.DIRECTIVE_CONTENT ->
                mapper.treeToValue(payloadNode, ContentPayload.class);
            case ProtocolConstants.DIRECTIVE_LOADING ->
                mapper.treeToValue(payloadNode, LoadingPayload.class);
            case ProtocolConstants.DIRECTIVE_USAGE ->
                mapper.treeToValue(payloadNode, UsagePayload.class);
            case ProtocolConstants.DIRECTIVE_CONTEXT_CHECKPOINT ->
                mapper.treeToValue(payloadNode, ContextCheckpointPayload.class);
            case ProtocolConstants.DIRECTIVE_ERROR ->
                mapper.treeToValue(payloadNode, ErrorPayload.class);
            default -> throw ProtocolException.unsupportedDirective(name);
          };
      Frame frame = new Frame(header, payload);
      frame.validate();
      return frame;
    }
  }
}
