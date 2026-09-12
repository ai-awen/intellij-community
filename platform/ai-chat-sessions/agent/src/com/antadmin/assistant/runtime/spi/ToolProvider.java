package com.antadmin.assistant.runtime.spi;

import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.Sink;
import com.google.adk.tools.BaseTool;
import java.util.List;

/** Supplies the tools of one request. The host applies its own authorization first. */
public interface ToolProvider {

  List<BaseTool> provide(RunRequest request);

  /**
   * Supplies the tools of one request and gives them the stream sink. The default ignores the sink.
   */
  default List<BaseTool> provide(RunRequest request, Sink sink) {
    return provide(request);
  }
}
