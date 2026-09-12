// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.util.io.HttpRequests
import java.net.HttpURLConnection

/**
 * Calls the Java ADK assistant HTTP API.
 *
 * The client posts one chat task, then reads the NDJSON pull stream until the protocol finish frame.
 */
internal class AiAgentAdkClient(
  private val adkBaseUrl: String = AiAgentAdkProtocol.DEFAULT_ADK_URL,
) {
  fun createTask(
    conversationId: String,
    model: String,
    apiKey: String,
    modelBaseUrl: String,
    messages: List<Pair<String, String>>,
    workingDirectory: String = "",
    toolAccessMode: String = "",
  ): String {
    val body = AiAgentAdkProtocol.streamChatBody(conversationId, model, messages, workingDirectory, toolAccessMode)
    val headers = AiAgentAdkProtocol.headers(apiKey, model, modelBaseUrl)
    val response = HttpRequests.post(AiAgentAdkProtocol.streamChatUrl(adkBaseUrl), HttpRequests.JSON_CONTENT_TYPE)
      .gzip(false)
      .tuner { connection -> applyHeaders(connection as HttpURLConnection, headers) }
      .connect { request ->
        request.write(body)
        request.readString()
      }
    return AiAgentAdkProtocol.parseTaskId(response)
  }

  /** Sends one user decision for a pending tool confirmation. */
  fun confirmTool(taskId: String, confirmationId: String, confirmed: Boolean) {
    val body = AiAgentAdkProtocol.toolConfirmationBody(taskId, confirmationId, confirmed)
    HttpRequests.post(AiAgentAdkProtocol.toolConfirmationUrl(adkBaseUrl), HttpRequests.JSON_CONTENT_TYPE)
      .gzip(false)
      .connect { request ->
        request.write(body)
        request.readString()
      }
  }

  /**
   * Reads one long-poll stream of the task. [onEvent] receives every protocol event.
   * The call returns when the stream ends or the protocol finish frame arrives.
   */
  fun pullUntilFinish(taskId: String, onEvent: (AiAgentStreamEvent) -> Unit) {
    val url = AiAgentAdkProtocol.streamPullUrl(adkBaseUrl, taskId, AiAgentAdkProtocol.INITIAL_LAST_ID)
    HttpRequests.request(url)
      .gzip(false)
      .readTimeout(120_000)
      .connect { request ->
        request.reader.useLines { lines ->
          for (line in lines) {
            val events = AiAgentAdkProtocol.parseNdjsonLine(line)
            for (event in events) {
              onEvent(event)
              if (event.kind == AiAgentStreamEvent.Kind.FINISH || event.kind == AiAgentStreamEvent.Kind.ERROR) {
                return@connect
              }
            }
          }
        }
      }
  }

  private fun applyHeaders(connection: HttpURLConnection, headers: Map<String, String>) {
    for ((name, value) in headers) {
      connection.setRequestProperty(name, value)
    }
  }
}

internal fun selectedModelId(selectedItem: String?, settings: AiAgentSettings, defaultLabel: String): String {
  val selected = selectedItem.orEmpty().trim()
  if (selected.isNotEmpty() && selected != defaultLabel) {
    return selected
  }
  return settings.models.firstOrNull().orEmpty()
}

internal fun roleOf(author: AiChatAuthor): String = when (author) {
  AiChatAuthor.USER -> "user"
  AiChatAuthor.ASSISTANT -> "assistant"
}

internal fun historyMessages(messages: List<AiChatMessage>): List<Pair<String, String>> {
  val history = ArrayList<Pair<String, String>>()
  for (message in messages) {
    if (message is AiChatMessage.Text && message.text.isNotEmpty()) {
      history.add(roleOf(message.author) to message.text)
    }
  }
  return history
}
