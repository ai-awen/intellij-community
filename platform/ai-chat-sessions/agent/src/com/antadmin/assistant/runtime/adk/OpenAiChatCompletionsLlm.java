package com.antadmin.assistant.runtime.adk;

import com.antadmin.assistant.runtime.openai.OpenAiCompatibleConfig;
import com.google.adk.models.BaseLlm;
import com.google.adk.models.BaseLlmConnection;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.FlowableEmitter;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Streams one OpenAI-compatible chat completions model for ADK.
 *
 * <p>This model replaces the ADK chat completions driver, because that driver drops the
 * {@code reasoning_content} text of a thinking model. Every other frame keeps the ADK shape, so the
 * agent flow, the tools and the client protocol stay unchanged.
 */
public final class OpenAiChatCompletionsLlm extends BaseLlm {

  private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(10);
  private static final int ERROR_BODY_LIMIT = 300;

  private final OpenAiCompatibleConfig config;
  private final HttpClient httpClient;

  public OpenAiChatCompletionsLlm(OpenAiCompatibleConfig config) {
    this(config, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build());
  }

  OpenAiChatCompletionsLlm(OpenAiCompatibleConfig config, HttpClient httpClient) {
    super(Objects.requireNonNull(config, "config").model());
    if (!config.configured()) {
      throw new IllegalStateException(
          "missing model api key, model or base url in the request header");
    }
    this.config = config;
    this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
  }

  @Override
  public Flowable<LlmResponse> generateContent(LlmRequest llmRequest, boolean stream) {
    String body = OpenAiChatCompletionsCodec.requestBody(llmRequest, stream);
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(config.chatCompletionsUrl()))
            .timeout(REQUEST_TIMEOUT)
            .header("Authorization", "Bearer " + config.apiKey())
            .header("Content-Type", "application/json")
            .header("Accept", stream ? "text/event-stream" : "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .build();
    return Flowable.create(emitter -> {
      var responseBody = new AtomicReference<InputStream>();
      var responseFuture = httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
      emitter.setCancellable(() -> {
        responseFuture.cancel(true);
        var content = responseBody.getAndSet(null);
        if (content != null) content.close();
      });
      responseFuture.whenComplete((response, error) -> {
        if (error != null) {
          emitter.tryOnError(error);
          return;
        }
        try (var content = response.body()) {
          responseBody.set(content);
          if (emitter.isCancelled()) return;
          if (response.statusCode() < 200 || response.statusCode() >= 300) {
            emitter.tryOnError(new IllegalStateException("model HTTP " + response.statusCode() + ": " + trim(toString(content))));
            return;
          }
          var collector = new OpenAiChatCompletionsCodec.Stream();
          if (stream) {
            readStream(collector, content, emitter);
          }
          else {
            for (var value : collector.acceptBody(toString(content))) emitter.onNext(value);
          }
          emitter.onComplete();
        }
        catch (IOException failure) {
          emitter.tryOnError(failure);
        }
        finally {
          responseBody.set(null);
        }
      }).exceptionally(failure -> {
        emitter.tryOnError(failure);
        return null;
      });
    }, BackpressureStrategy.BUFFER);
  }

  @Override
  public BaseLlmConnection connect(LlmRequest llmRequest) {
    throw new UnsupportedOperationException(
        "Streaming connections are not supported for chat completions.");
  }

  private static void readStream(
      OpenAiChatCompletionsCodec.Stream collector,
      InputStream content,
      FlowableEmitter<LlmResponse> emitter)
      throws IOException {
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(content, StandardCharsets.UTF_8))) {
      String line;
      while (!emitter.isCancelled() && (line = reader.readLine()) != null) {
        for (LlmResponse value : collector.acceptLine(line)) {
          emitter.onNext(value);
        }
      }
    }
  }

  private static String toString(InputStream content) throws IOException {
    return new String(content.readAllBytes(), StandardCharsets.UTF_8);
  }

  private static String trim(String body) {
    String trimmed = body == null ? "" : body.trim();
    return trimmed.length() > ERROR_BODY_LIMIT ? trimmed.substring(0, ERROR_BODY_LIMIT) : trimmed;
  }
}
