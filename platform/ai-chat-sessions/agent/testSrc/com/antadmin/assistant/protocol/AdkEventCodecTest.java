package com.antadmin.assistant.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class AdkEventCodecTest {

  @Test
  void everyFrameTravelsInTheAssistantFrameMetadata() {
    String json = ProtocolCodec.marshalAdkEventFrame(Frames.markdown("item-1", "finish", "hi"), "invocation-1");
    AdkEvent event = ProtocolCodec.unmarshalAdkEvent(json);
    assertEquals("invocation-1", event.invocationId());
    assertEquals("assistant", event.author());
    assertTrue(event.id().startsWith("assistant-event-item-1-"));
    assertTrue(event.timestamp() > 0);
    assertNotNull(event.actions().stateDelta());
    assertNotNull(event.actions().artifactDelta());
    assertNotNull(event.actions().requestedAuthConfigs());
    assertNotNull(event.actions().requestedToolConfirmations());
    Frame frame = ProtocolCodec.assistantFrame(event);
    assertEquals("hi", frame.content().data());
  }

  @Test
  void aPendingApprovalBecomesARequestedToolConfirmation() {
    Frame frame =
        Frames.toolApproval(
            new ToolApprovalRecord(
                "call-1",
                "call-1",
                "fetch",
                Map.of("url", "https://a.test"),
                "允许访问该地址吗",
                ProtocolConstants.TOOL_APPROVAL_STATUS_PENDING));
    AdkEvent event = ProtocolCodec.unmarshalAdkEvent(ProtocolCodec.marshalAdkEventFrame(frame, "invocation-1"));
    AdkToolConfirmation confirmation = event.actions().requestedToolConfirmations().get("call-1");
    assertNotNull(confirmation);
    assertEquals("允许访问该地址吗", confirmation.hint());
    assertEquals(false, confirmation.confirmed());
    assertEquals("https://a.test", confirmation.payload().get("url"));
  }

  @Test
  void anEventWithoutTheAssistantFrameIsRejected() {
    String json =
        "{\"id\":\"e1\",\"invocationId\":\"i1\",\"actions\":{\"stateDelta\":{},\"artifactDelta\":{},"
            + "\"requestedAuthConfigs\":{},\"requestedToolConfirmations\":{}},\"customMetadata\":{},"
            + "\"timestamp\":1}";
    assertThrows(ProtocolException.class, () -> ProtocolCodec.unmarshalAdkEvent(json));
  }
}
