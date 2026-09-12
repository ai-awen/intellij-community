package com.antadmin.assistant.runtime.tools;

import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.Sink;
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry;
import com.antadmin.assistant.runtime.spi.ToolProvider;
import com.google.adk.tools.BaseTool;
import com.google.adk.tools.FunctionTool;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Supplies the workspace {@code files} and {@code terminal_exec} tools for one request. */
public final class WorkspaceToolProvider implements ToolProvider {

  private final ConfirmationRegistry confirmations;

  public WorkspaceToolProvider(ConfirmationRegistry confirmations) {
    this.confirmations = Objects.requireNonNull(confirmations, "confirmations");
  }

  @Override
  public List<BaseTool> provide(RunRequest request) {
    return provide(request, frame -> {});
  }

  @Override
  public List<BaseTool> provide(RunRequest request, Sink sink) {
    Path workspace = FilesTool.resolveWorkspace(request.workingDirectory());
    boolean requireConfirmation = !FilesTool.isFullAccess(request.toolAccessMode());
    List<BaseTool> tools = new ArrayList<>();
    FilesTool files =
        new FilesTool(workspace, confirmations, request.taskId(), requireConfirmation, sink);
    tools.add(FunctionTool.create(files, FilesTool.NAME));
    TerminalTool terminal =
        new TerminalTool(workspace, confirmations, request.taskId(), requireConfirmation, sink);
    tools.add(FunctionTool.create(terminal, TerminalTool.NAME));
    return List.copyOf(tools);
  }
}
