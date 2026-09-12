package com.antadmin.assistant.runtime.adk;

import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.spi.PromptProvider;
import com.antadmin.assistant.runtime.tools.FilesTool;
import com.antadmin.assistant.runtime.tools.TerminalTool;

/** Builds the agent instruction from the workspace root of the request. */
public final class WorkspacePromptProvider implements PromptProvider {

  @Override
  public String instruction(RunRequest request) {
    String workspace = request.workingDirectory() == null ? "" : request.workingDirectory().trim();
    StringBuilder builder = new StringBuilder();
    builder.append("You are the coding assistant of one IntelliJ project.\n");
    if (workspace.isEmpty()) {
      builder.append("The workspace root is unknown. Ask the user for a path before you edit a file.\n");
    } else {
      builder.append("Workspace root: ").append(workspace).append('\n');
      builder.append("Resolve a relative file path against this workspace root.\n");
    }
    builder.append("Use the ").append(FilesTool.NAME).append(" tool to read or edit a file.\n");
    builder.append("action=read loads the file.\n");
    builder.append("action=edit replaces the whole file.\n");
    builder.append("An empty content value deletes the file.\n");
    builder.append("An edit of a missing file creates it.\n");
    builder.append("Use the ").append(TerminalTool.NAME).append(" tool to run one local command.\n");
    builder.append("The command runs in the workspace. It does not keep a shell.\n");
    builder.append("Stay inside the workspace root.");
    return builder.toString();
  }
}
