package com.antadmin.assistant.runtime.adk;

import com.antadmin.assistant.protocol.Frames;
import com.antadmin.assistant.protocol.ProtocolConstants;
import com.antadmin.assistant.runtime.AssistantRuntime;
import com.antadmin.assistant.runtime.Message;
import com.antadmin.assistant.runtime.MessagePart;
import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.Sink;
import com.antadmin.assistant.runtime.adapter.AdkEventAdapter;
import com.antadmin.assistant.runtime.spi.Authorization;
import com.antadmin.assistant.runtime.spi.ModelResolver;
import com.antadmin.assistant.runtime.spi.PromptProvider;
import com.antadmin.assistant.runtime.spi.ToolProvider;
import com.google.adk.agents.LlmAgent;
import com.google.adk.agents.RunConfig;
import com.google.adk.events.Event;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.sessions.Session;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.Part;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Assistant runtime on Google ADK for Java. It resolves the model, the tools and the instruction
 * through the host interfaces, so this class imports no server package.
 */
public final class AdkAssistantRuntime implements AssistantRuntime {

  private static final String AGENT_NAME = "assistant";

  private final ModelResolver modelResolver;
  private final ToolProvider toolProvider;
  private final PromptProvider promptProvider;
  private final Authorization authorization;

  public AdkAssistantRuntime(
      ModelResolver modelResolver,
      ToolProvider toolProvider,
      PromptProvider promptProvider,
      Authorization authorization) {
    this.modelResolver = Objects.requireNonNull(modelResolver, "modelResolver");
    this.toolProvider = Objects.requireNonNull(toolProvider, "toolProvider");
    this.promptProvider = Objects.requireNonNull(promptProvider, "promptProvider");
    this.authorization = Objects.requireNonNull(authorization, "authorization");
  }

  @Override
  public void run(RunRequest request, Sink sink) {
    authorization.authorize(request);
    sink.accept(Frames.renderAgent());
    sink.accept(Frames.control(ProtocolConstants.PROCESS_START));
    try {
      runAgent(request, sink);
      sink.accept(Frames.finish());
    } catch (RuntimeException error) {
      String message = error.getMessage() == null ? ProtocolConstants.ERROR_MESSAGE_DEFAULT : error.getMessage();
      sink.acceptAll(
          Frames.errorAndFinish(ProtocolConstants.ERROR_CODE_ASSISTANT_STREAM, message, ""));
      throw error;
    }
  }

  private void runAgent(RunRequest request, Sink sink) {
    LlmAgent agent = buildAgent(request, sink);
    InMemoryRunner runner = new InMemoryRunner(agent, AGENT_NAME);
    String userId = request.userUid() == null || request.userUid().isBlank() ? "anonymous" : request.userUid();
    Session session = runner.sessionService().createSession(AGENT_NAME, userId).blockingGet();

    List<Content> history = historyContents(request);
    for (Content content : history) {
      Event event = Event.builder().author(authorOf(content)).content(content).build();
      runner.sessionService().appendEvent(session, event).blockingGet();
    }

    Content message = latestUserContent(request);
    AdkEventAdapter adapter =
        new AdkEventAdapter(
            session.id(), modelResolver.providerLabel(request), modelResolver.modelLabel(request));
    // SSE mode streams one incremental event per model delta, so the client renders the text and
    // the thinking of the model while the turn runs.
    RunConfig runConfig =
        RunConfig.builder().streamingMode(RunConfig.StreamingMode.SSE).build();
    runner
        .runAsync(userId, session.id(), message, runConfig)
        .blockingForEach(event -> sink.acceptAll(adapter.frames(event)));
  }

  private LlmAgent buildAgent(RunRequest request, Sink sink) {
    LlmAgent.Builder builder =
        LlmAgent.builder()
            .name(AGENT_NAME)
            .description("ant-admin assistant agent")
            .model(modelResolver.resolve(request))
            .instruction(instructionOf(request));
    List<com.google.adk.tools.BaseTool> tools = toolProvider.provide(request, sink);
    if (tools != null && !tools.isEmpty()) {
      builder.tools(tools);
    }
    GenerateContentConfig config = generateContentConfig(request);
    if (config != null) {
      builder.generateContentConfig(config);
    }
    return builder.build();
  }

  private String instructionOf(RunRequest request) {
    String instruction = promptProvider.instruction(request);
    String systemFromMessages = systemInstruction(request);
    if (instruction == null || instruction.isBlank()) {
      return systemFromMessages;
    }
    if (systemFromMessages.isBlank()) {
      return instruction;
    }
    return instruction + "\n\n" + systemFromMessages;
  }

  private static String systemInstruction(RunRequest request) {
    StringBuilder builder = new StringBuilder();
    for (Message message : request.messagesOrEmpty()) {
      if (Message.ROLE_SYSTEM.equals(message.role()) && message.content() != null) {
        if (!builder.isEmpty()) {
          builder.append("\n\n");
        }
        builder.append(message.content());
      }
    }
    return builder.toString();
  }

  private static GenerateContentConfig generateContentConfig(RunRequest request) {
    if (request.temperature() == null && request.maxTokens() == null) {
      return null;
    }
    GenerateContentConfig.Builder builder = GenerateContentConfig.builder();
    if (request.temperature() != null) {
      builder.temperature(request.temperature().floatValue());
    }
    if (request.maxTokens() != null) {
      builder.maxOutputTokens(request.maxTokens());
    }
    return builder.build();
  }

  /** Returns every message before the last user message, as ADK history contents. */
  private static List<Content> historyContents(RunRequest request) {
    List<Message> messages = request.messagesOrEmpty();
    int lastUser = lastUserIndex(messages);
    List<Content> contents = new ArrayList<>();
    for (int index = 0; index < messages.size(); index++) {
      if (index == lastUser) {
        continue;
      }
      Message message = messages.get(index);
      if (Message.ROLE_SYSTEM.equals(message.role())) {
        continue;
      }
      Content content = contentOf(message);
      if (content != null) {
        contents.add(content);
      }
    }
    return contents;
  }

  private static Content latestUserContent(RunRequest request) {
    List<Message> messages = request.messagesOrEmpty();
    int lastUser = lastUserIndex(messages);
    if (lastUser < 0) {
      return Content.builder().role("user").parts(List.of(Part.fromText(""))).build();
    }
    Content content = contentOf(messages.get(lastUser));
    if (content == null) {
      return Content.builder().role("user").parts(List.of(Part.fromText(""))).build();
    }
    return content;
  }

  private static int lastUserIndex(List<Message> messages) {
    for (int index = messages.size() - 1; index >= 0; index--) {
      if (Message.ROLE_USER.equals(messages.get(index).role())) {
        return index;
      }
    }
    return -1;
  }

  private static Content contentOf(Message message) {
    List<Part> parts = new ArrayList<>();
    for (MessagePart part : message.partsOrEmpty()) {
      if (MessagePart.TYPE_TEXT.equals(part.type()) && part.value() != null && !part.value().isEmpty()) {
        parts.add(Part.fromText(part.value()));
      }
    }
    if (parts.isEmpty() && message.content() != null && !message.content().isEmpty()) {
      parts.add(Part.fromText(message.content()));
    }
    if (parts.isEmpty()) {
      return null;
    }
    return Content.builder().role(roleOf(message)).parts(parts).build();
  }

  private static String roleOf(Message message) {
    return Message.ROLE_ASSISTANT.equals(message.role()) ? "model" : "user";
  }

  private static String authorOf(Content content) {
    return "model".equals(content.role().orElse("user")) ? AGENT_NAME : "user";
  }
}
