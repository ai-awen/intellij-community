// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** One protocol frame that the chat panel can render. */
internal data class AiAgentStreamEvent(
  val lastId: String,
  val kind: Kind,
  val itemId: String = "",
  val text: String = "",
) {
  enum class Kind {
    MARKDOWN,
    ERROR,
    FINISH,
    OTHER,
  }
}

/**
 * Wire helpers of the Java ADK assistant HTTP API.
 *
 * The client sends the agent settings as request headers. The ADK host uses those values for the model call.
 */
internal object AiAgentAdkProtocol {
  const val HEADER_API_KEY: String = "X-Assistant-Api-Key"
  const val HEADER_MODEL: String = "X-Assistant-Model"
  const val HEADER_BASE_URL: String = "X-Assistant-Base-Url"
  const val DEFAULT_ADK_URL: String = "http://127.0.0.1:2083"
  const val INITIAL_LAST_ID: String = "0-0"

  fun trimSlash(url: String): String = url.trim().trimEnd('/')

  fun streamChatUrl(adkBaseUrl: String): String = trimSlash(adkBaseUrl) + "/api/assistant/chat/stream"

  fun streamPullUrl(adkBaseUrl: String, taskId: String, lastId: String): String {
    val encodedTask = URLEncoder.encode(taskId, StandardCharsets.UTF_8)
    val encodedLastId = URLEncoder.encode(lastId.ifEmpty { INITIAL_LAST_ID }, StandardCharsets.UTF_8)
    return trimSlash(adkBaseUrl) + "/api/assistant/chat/stream-pull?taskId=" + encodedTask + "&lastId=" + encodedLastId
  }

  fun headers(apiKey: String, model: String, baseUrl: String): Map<String, String> {
    val headers = LinkedHashMap<String, String>()
    putHeader(headers, HEADER_API_KEY, apiKey)
    putHeader(headers, HEADER_MODEL, model)
    putHeader(headers, HEADER_BASE_URL, baseUrl)
    return headers
  }

  fun streamChatBody(conversationId: String, model: String, messages: List<Pair<String, String>>): String {
    val root = JsonObject()
    if (conversationId.isNotEmpty()) {
      root.addProperty("conversationId", conversationId)
    }
    root.addProperty("desktop", true)
    if (model.isNotEmpty()) {
      root.addProperty("model", model)
    }
    val list = JsonArray()
    for ((role, content) in messages) {
      val item = JsonObject()
      item.addProperty("role", role)
      item.addProperty("content", content)
      list.add(item)
    }
    root.add("messages", list)
    return root.toString()
  }

  fun parseTaskId(responseJson: String): String {
    val root = parseObject(responseJson) ?: throw IllegalStateException("the ADK response is not JSON")
    val code = root.get("code")?.asInt ?: 0
    if (code != 200) {
      val message = root.get("msg")?.asString.orEmpty().ifEmpty { "the ADK request failed" }
      throw IllegalStateException(message)
    }
    val data = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject
    val taskId = data?.get("taskId")?.asString.orEmpty().trim()
    if (taskId.isEmpty()) {
      throw IllegalStateException("the ADK response has no task id")
    }
    return taskId
  }

  fun parseNdjsonLine(line: String): List<AiAgentStreamEvent> {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) {
      return emptyList()
    }
    val envelope = parseObject(trimmed) ?: return emptyList()
    val lastId = envelope.get("messageId")?.asString.orEmpty().ifEmpty { INITIAL_LAST_ID }
    val payload = envelope.get("payload")?.asString.orEmpty()
    if (payload.isEmpty()) {
      return emptyList()
    }
    val events = ArrayList<AiAgentStreamEvent>()
    for (segment in payload.split('\n')) {
      val event = parsePayloadEvent(segment, lastId) ?: continue
      events.add(event)
    }
    return events
  }

  private fun parsePayloadEvent(segment: String, lastId: String): AiAgentStreamEvent? {
    val root = parseObject(segment) ?: return null
    val frame = frameObject(root) ?: return null
    val name = frame.get("header")?.takeIf { it.isJsonObject }?.asJsonObject?.get("name")?.asString.orEmpty()
    val payload = frame.get("payload")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    return when (name) {
      "content" -> {
        val type = payload.get("type")?.asString.orEmpty()
        if (type != "markdown" && type != "thinking") {
          AiAgentStreamEvent(lastId, AiAgentStreamEvent.Kind.OTHER)
        }
        else {
          AiAgentStreamEvent(
            lastId = lastId,
            kind = AiAgentStreamEvent.Kind.MARKDOWN,
            itemId = payload.get("id")?.asString.orEmpty(),
            text = payload.get("data")?.asString.orEmpty(),
          )
        }
      }
      "Error" -> AiAgentStreamEvent(
        lastId = lastId,
        kind = AiAgentStreamEvent.Kind.ERROR,
        text = payload.get("message")?.asString.orEmpty(),
      )
      "control" -> {
        val process = payload.get("processControl")?.asString.orEmpty()
        if (process == "Finish") {
          AiAgentStreamEvent(lastId, AiAgentStreamEvent.Kind.FINISH)
        }
        else {
          AiAgentStreamEvent(lastId, AiAgentStreamEvent.Kind.OTHER)
        }
      }
      else -> AiAgentStreamEvent(lastId, AiAgentStreamEvent.Kind.OTHER)
    }
  }

  private fun frameObject(root: JsonObject): JsonObject? {
    val metadata = root.get("customMetadata")?.takeIf { it.isJsonObject }?.asJsonObject
    val nested = metadata?.get("assistantFrame")?.takeIf { it.isJsonObject }?.asJsonObject
    if (nested != null) {
      return nested
    }
    return if (root.get("header")?.isJsonObject == true) root else null
  }

  private fun putHeader(headers: MutableMap<String, String>, name: String, value: String) {
    val trimmed = value.trim()
    if (trimmed.isNotEmpty()) {
      headers[name] = trimmed
    }
  }

  private fun parseObject(json: String): JsonObject? {
    val element: JsonElement = try {
      JsonParser.parseString(json)
    }
    catch (_: Exception) {
      return null
    }
    return if (element.isJsonObject) element.asJsonObject else null
  }
}
