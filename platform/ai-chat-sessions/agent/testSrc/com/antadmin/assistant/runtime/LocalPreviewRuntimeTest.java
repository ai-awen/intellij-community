package com.antadmin.assistant.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.antadmin.assistant.protocol.Frame;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.runtime.spi.Authorization;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LocalPreviewRuntimeTest {

  @Test
  void latestUserTextReadsTheLastUserMessage() {
    RunRequest request =
        RunRequest.builder()
            .taskId("task-1")
            .messages(
                List.of(
                    new Message("", Message.ROLE_SYSTEM, "sys", List.of(), List.of(), "", "", null),
                    Message.user("hello")))
            .build();
    assertEquals("hello", LocalPreviewRuntime.latestUserText(request));
  }

  @Test
  void thePreviewRuntimeEmitsRenderStartMarkdownAndFinish() {
    List<Frame> frames = new ArrayList<>();
    LocalPreviewRuntime runtime = new LocalPreviewRuntime(Authorization.permitAll(), 0);
    runtime.run(
        RunRequest.builder().taskId("task-1").messages(List.of(Message.user("你好"))).build(),
        frames::add);
    assertEquals(ProtocolConstants.SCENE_AGENT, frames.get(0).render().scene());
    assertEquals(ProtocolConstants.PROCESS_START, frames.get(1).control().processControl());
    assertEquals(ProtocolConstants.CONTENT_TYPE_MARKDOWN, frames.get(2).content().type());
    assertTrue(frames.get(2).content().data().contains("你好"));
    assertEquals(ProtocolConstants.CONTENT_STATUS_FINISH, frames.get(3).content().status());
    assertEquals(ProtocolConstants.PROCESS_FINISH, frames.get(4).control().processControl());
  }
}
