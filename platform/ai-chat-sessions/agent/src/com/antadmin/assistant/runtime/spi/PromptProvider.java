package com.antadmin.assistant.runtime.spi;

import com.antadmin.assistant.runtime.RunRequest;

/** Loads the system instruction of one request from the prompt templates of the host. */
public interface PromptProvider {

  String instruction(RunRequest request);
}
