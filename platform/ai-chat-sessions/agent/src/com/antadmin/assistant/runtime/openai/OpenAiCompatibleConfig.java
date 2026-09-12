package com.antadmin.assistant.runtime.openai;

/**
 * Connection of one OpenAI-compatible chat completions endpoint. The host supplies every field on
 * the request. The runtime never reads a yaml model.
 *
 * @param baseUrl API root such as {@code https://ai.gitee.com/v1}
 * @param apiKey bearer token of the provider
 * @param model model id such as {@code deepseek-v4-flash-0731}
 * @param providerKey business key of the provider
 */
public record OpenAiCompatibleConfig(String baseUrl, String apiKey, String model, String providerKey) {

  public OpenAiCompatibleConfig {
    baseUrl = trimTrailingSlash(baseUrl == null ? "" : baseUrl.trim());
    apiKey = apiKey == null ? "" : apiKey.trim();
    model = model == null ? "" : model.trim();
    providerKey = providerKey == null ? "" : providerKey.trim();
  }

  public static OpenAiCompatibleConfig fromRequest(String baseUrl, String apiKey, String model) {
    return new OpenAiCompatibleConfig(baseUrl, apiKey, model, "");
  }

  public boolean configured() {
    return !baseUrl.isEmpty() && !apiKey.isEmpty() && !model.isEmpty();
  }

  public String chatCompletionsUrl() {
    if (baseUrl.endsWith("/chat/completions")) {
      return baseUrl;
    }
    return baseUrl + "/chat/completions";
  }

  private static String trimTrailingSlash(String value) {
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }
}
