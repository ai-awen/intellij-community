package com.antadmin.assistant.runtime.adk;

import com.antadmin.assistant.runtime.RunRequest;
import com.antadmin.assistant.runtime.openai.OpenAiCompatibleConfig;
import com.antadmin.assistant.runtime.spi.ModelResolver;
import com.google.adk.models.BaseLlm;

/**
 * Resolves an OpenAI-compatible chat model from the request headers. The host supplies the api key,
 * the model and the base URL.
 *
 * <p>The model keeps the reasoning text of a thinking model, because the ADK chat completions
 * driver drops it.
 */
public final class OpenAiCompatibleModelResolver implements ModelResolver {

  @Override
  public BaseLlm resolve(RunRequest request) {
    OpenAiCompatibleConfig config =
        OpenAiCompatibleConfig.fromRequest(request.baseUrl(), request.apiKey(), request.model());
    if (!config.configured()) {
      throw new IllegalStateException("missing model api key, model or base url in the request header");
    }
    return new OpenAiChatCompletionsLlm(config);
  }

  @Override
  public String providerLabel(RunRequest request) {
    String provider = request.providerKey();
    return provider == null || provider.isBlank() ? "openai" : provider;
  }

  @Override
  public String modelLabel(RunRequest request) {
    return request.model();
  }
}
