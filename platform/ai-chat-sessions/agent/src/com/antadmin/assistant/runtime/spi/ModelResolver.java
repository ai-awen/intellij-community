package com.antadmin.assistant.runtime.spi;

import com.antadmin.assistant.runtime.RunRequest;
import com.google.adk.models.BaseLlm;

/** Resolves the model backend of one request. The host owns the credentials. */
public interface ModelResolver {

  BaseLlm resolve(RunRequest request);

  /** Returns the provider label of the usage frames. */
  default String providerLabel(RunRequest request) {
    return request.providerKey();
  }

  /** Returns the model label of the usage frames. */
  default String modelLabel(RunRequest request) {
    return request.model();
  }
}
