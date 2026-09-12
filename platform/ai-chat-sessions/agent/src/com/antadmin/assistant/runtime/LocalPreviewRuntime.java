package com.antadmin.assistant.runtime;

import com.antadmin.assistant.protocol.Frames;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.runtime.spi.Authorization;
import java.util.List;

/**
 * Built-in preview runtime. It emits protocol frames without a model provider, so the client can
 * send a message and render the stream. Replace this bean when a real model configuration arrives.
 */
public final class LocalPreviewRuntime implements AssistantRuntime {

  public static final String ITEM_ID_PREFIX = "assistant-markdown-";
  public static final long CHUNK_DELAY_MS = 80;

  private final Authorization authorization;
  private final long chunkDelayMs;

  public LocalPreviewRuntime(Authorization authorization) {
    this(authorization, CHUNK_DELAY_MS);
  }

  public LocalPreviewRuntime(Authorization authorization, long chunkDelayMs) {
    this.authorization = authorization == null ? Authorization.permitAll() : authorization;
    this.chunkDelayMs = Math.max(0, chunkDelayMs);
  }

  @Override
  public void run(RunRequest request, Sink sink) {
    authorization.authorize(request);
    sink.accept(Frames.renderAgent());
    sink.accept(Frames.control(ProtocolConstants.PROCESS_START));
    String itemId = ITEM_ID_PREFIX + request.taskId();
    for (String chunk : chunks(request)) {
      sink.accept(Frames.markdown(itemId, ProtocolConstants.CONTENT_STATUS_RUNNING, chunk));
      sleepQuietly();
    }
    sink.accept(Frames.markdown(itemId, ProtocolConstants.CONTENT_STATUS_FINISH, ""));
    sink.accept(Frames.finish());
  }

  static List<String> chunks(RunRequest request) {
    String prompt = latestUserText(request);
    String reply = "已收到消息。当前使用内置预览接口，后续接入模型配置后会替换这段回复。\n\n你刚才说：" + prompt;
    return List.of(reply);
  }

  static String latestUserText(RunRequest request) {
    List<Message> messages = request.messagesOrEmpty();
    for (int index = messages.size() - 1; index >= 0; index--) {
      Message message = messages.get(index);
      if (!Message.ROLE_USER.equals(message.role())) {
        continue;
      }
      StringBuilder text = new StringBuilder();
      for (MessagePart part : message.partsOrEmpty()) {
        if (MessagePart.TYPE_TEXT.equals(part.type()) && part.value() != null && !part.value().isBlank()) {
          if (!text.isEmpty()) {
            text.append('\n');
          }
          text.append(part.value().trim());
        }
      }
      if (text.isEmpty() && message.content() != null && !message.content().isBlank()) {
        return message.content().trim();
      }
      if (!text.isEmpty()) {
        return text.toString();
      }
    }
    return "";
  }

  private void sleepQuietly() {
    if (chunkDelayMs <= 0) {
      return;
    }
    try {
      Thread.sleep(chunkDelayMs);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
    }
  }
}
