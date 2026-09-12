package com.antadmin.assistant.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class FrameCodecTest {

  @Test
  void controlFrameKeepsTheWireShape() {
    String json = ProtocolCodec.marshal(Frames.finish());
    assertEquals("{\"header\":{\"name\":\"control\"},\"payload\":{\"processControl\":\"Finish\"}}", json);
    Frame decoded = ProtocolCodec.unmarshal(json);
    assertEquals(ProtocolConstants.PROCESS_FINISH, decoded.control().processControl());
  }

  @Test
  void renderFrameOnlyAcceptsTheAgentScene() {
    assertEquals(
        "{\"header\":{\"name\":\"render\"},\"payload\":{\"scene\":\"agent\"}}",
        ProtocolCodec.marshal(Frames.renderAgent()));
    assertThrows(ProtocolException.class, () -> ProtocolCodec.marshal(Frames.render("other")));
  }

  @Test
  void contentFrameAppliesTheDefaultProtocolVersion() {
    String json = ProtocolCodec.marshal(Frames.markdown("item-1", "running", "hello"));
    assertEquals(
        "{\"header\":{\"name\":\"content\"},\"payload\":{\"id\":\"item-1\",\"type\":\"markdown\","
            + "\"protocolVersion\":\"default\",\"status\":\"running\",\"data\":\"hello\"}}",
        json);
  }

  @Test
  void errorFrameUsesTheSystemNamespaceAndTheStableTitle() {
    String json = ProtocolCodec.marshal(Frames.upstreamError("boom"));
    assertEquals(
        "{\"header\":{\"nameSpace\":\"System\",\"name\":\"Error\"},"
            + "\"payload\":{\"code\":\"1701\",\"title\":\"模型服务错误\",\"message\":\"boom\"}}",
        json);
  }

  @Test
  void toolCallFrameCarriesTheRecordInTheExField() {
    Frame frame =
        Frames.toolCall(new ToolCallRecord("call-1", "fetch", Map.of("url", "https://a.test")));
    assertEquals("assistant-tool-call-call-1", frame.content().id());
    assertEquals(ProtocolConstants.CONTENT_STATUS_FINISH, frame.content().status());
    ToolCallRecord record = Frames.toolCallFromFrame(ProtocolCodec.unmarshal(ProtocolCodec.marshal(frame)));
    assertEquals("call-1", record.toolCallId());
    assertEquals("fetch", record.name());
    assertEquals("https://a.test", record.args().get("url"));
  }

  @Test
  void pendingApprovalFrameStaysRunningAndDecidedApprovalFinishes() {
    Frame pending =
        Frames.toolApproval(
            new ToolApprovalRecord(
                "call-1", "call-1", "fetch", Map.of(), "hint", ProtocolConstants.TOOL_APPROVAL_STATUS_PENDING));
    assertEquals(ProtocolConstants.CONTENT_STATUS_RUNNING, pending.content().status());
    Frame approved =
        Frames.toolApproval(
            new ToolApprovalRecord(
                "call-1", "call-1", "fetch", Map.of(), "hint", ProtocolConstants.TOOL_APPROVAL_STATUS_APPROVED));
    assertEquals(ProtocolConstants.CONTENT_STATUS_FINISH, approved.content().status());
  }

  @Test
  void htmlCharactersStayEscapedSoAToolTagCannotCloseEarly() {
    String tag =
        Frames.marshalToolMarkdownTag(
            new ToolTagPayload("call-1", "fetch", "default", Map.of(), Map.of("body", "</tool>"), null, null));
    assertTrue(tag.startsWith("<tool>"));
    assertTrue(tag.endsWith("</tool>"));
    assertTrue(tag.contains("\\u003c/tool\\u003e"));
  }

  @Test
  void usageFrameOmitsEveryZeroCountLikeTheGoEncoder() {
    UsagePayload payload =
        UsagePayload.builder()
            .scope(ProtocolConstants.USAGE_SCOPE_TURN)
            .status(ProtocolConstants.USAGE_STATUS_FINISH)
            .model("gpt-4o")
            .inputTokens(12)
            .totalTokens(20)
            .build();
    assertEquals(
        "{\"header\":{\"name\":\"usage\"},\"payload\":{\"scope\":\"turn\",\"status\":\"finish\","
            + "\"model\":\"gpt-4o\",\"inputTokens\":12,\"totalTokens\":20}}",
        ProtocolCodec.marshal(Frames.usage(payload)));
  }

  @Test
  void loadingFrameKeepsTheWireShape() {
    assertEquals(
        "{\"header\":{\"name\":\"loading\"},\"payload\":{\"id\":\"assistant-stream-loading\","
            + "\"type\":\"thinking\",\"status\":\"start\",\"text\":\"正在思考\"}}",
        ProtocolCodec.marshal(
            Frames.loading(
                "assistant-stream-loading",
                ProtocolConstants.LOADING_TYPE_THINKING,
                ProtocolConstants.LOADING_STATUS_START,
                "正在思考")));
  }

  @Test
  void usageFrameRejectsANegativeCount() {
    UsagePayload payload = UsagePayload.builder().inputTokens(-1).build();
    assertThrows(ProtocolException.class, () -> ProtocolCodec.marshal(Frames.usage(payload)));
  }

  @Test
  void contextCheckpointRequiresAMatchingDigest() {
    String summary = "summary";
    String covered = "message-1";
    ContextCheckpointPayload valid =
        new ContextCheckpointPayload(
            "checkpoint-1",
            1,
            "",
            summary,
            covered,
            100,
            10,
            ContextCheckpointPayload.digest(summary, covered),
            "2026-09-11T10:00:00Z");
    assertTrue(ProtocolCodec.marshal(Frames.contextCheckpoint(valid)).contains("checkpointId"));
    ContextCheckpointPayload broken =
        new ContextCheckpointPayload(
            "checkpoint-1", 1, "", summary, covered, 100, 10, "deadbeef", "2026-09-11T10:00:00Z");
    assertThrows(
        ProtocolException.class, () -> ProtocolCodec.marshal(Frames.contextCheckpoint(broken)));
  }
}
