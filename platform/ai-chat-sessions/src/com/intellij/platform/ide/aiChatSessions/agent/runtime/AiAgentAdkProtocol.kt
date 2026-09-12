// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.runtime

import com.intellij.platform.ide.aiChatSessions.AiChatSessionsBundle

import com.intellij.platform.ide.aiChatSessions.agent.model.*
import com.intellij.platform.ide.aiChatSessions.agent.service.*
import com.intellij.platform.ide.aiChatSessions.agent.persistence.*
import com.intellij.platform.ide.aiChatSessions.agent.runtime.*
import com.intellij.platform.ide.aiChatSessions.agent.settings.*
import com.intellij.platform.ide.aiChatSessions.agent.navigation.*
import com.intellij.platform.ide.aiChatSessions.agent.action.*
import com.intellij.platform.ide.aiChatSessions.agent.ui.editor.*
import com.intellij.platform.ide.aiChatSessions.agent.ui.settings.*
import com.intellij.platform.ide.aiChatSessions.agent.ui.session.*
import com.intellij.platform.ide.aiChatSessions.agent.ui.markdown.*
import com.intellij.platform.ide.aiChatSessions.agent.ui.scroll.*
import com.intellij.platform.ide.aiChatSessions.agent.ui.toolbar.*
import com.intellij.platform.ide.aiChatSessions.agent.ui.toolwindow.*
import com.intellij.platform.ide.aiChatSessions.agent.startup.*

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
  val status: String = "",
  val toolCallId: String = "",
  val toolName: String = "",
  val toolArgs: Map<String, String> = emptyMap(),
  val toolResult: Map<String, String> = emptyMap(),
) {
  enum class Kind {
    MARKDOWN,
    THINKING,
    THINKING_LOADING,
    TOOL_CALL,
    TOOL_RESULT,
    TOOL_APPROVAL,
    ERROR,
    FINISH,
    OTHER,
  }
}

/** Encodes assistant requests and decodes the existing event protocol. */
internal object AiAgentAdkProtocol {
  const val HEADER_API_KEY: String = "X-Assistant-Api-Key"
  const val HEADER_MODEL: String = "X-Assistant-Model"
  const val HEADER_BASE_URL: String = "X-Assistant-Base-Url"
  const val DEFAULT_ADK_URL: String = "http://127.0.0.1:2083"
  const val INITIAL_LAST_ID: String = "0-0"

  fun trimSlash(url: String): String = url.trim().trimEnd('/')

  fun streamChatUrl(adkBaseUrl: String): String = trimSlash(adkBaseUrl) + "/api/assistant/chat/stream"

  fun toolConfirmationUrl(adkBaseUrl: String): String = trimSlash(adkBaseUrl) + "/api/assistant/chat/tool-confirmation"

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

  fun streamChatBody(
    conversationId: String,
    model: String,
    messages: List<Pair<String, String>>,
    workingDirectory: String = "",
    toolAccessMode: String = "",
  ): String {
    val root = JsonObject()
    if (conversationId.isNotEmpty()) {
      root.addProperty("conversationId", conversationId)
    }
    root.addProperty("desktop", true)
    if (model.isNotEmpty()) {
      root.addProperty("model", model)
    }
    if (workingDirectory.isNotEmpty()) {
      root.addProperty("workingDirectory", workingDirectory)
    }
    if (toolAccessMode.isNotEmpty()) {
      root.addProperty("toolAccessMode", toolAccessMode)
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

  fun toolConfirmationBody(taskId: String, confirmationId: String, confirmed: Boolean): String {
    val root = JsonObject()
    root.addProperty("taskId", taskId)
    root.addProperty("confirmationId", confirmationId)
    root.addProperty("confirmed", confirmed)
    return root.toString()
  }

  fun toolAccessModeOf(permission: AiChatPermission): String = when (permission) {
    AiChatPermission.DEFAULT -> "default"
    AiChatPermission.FULL_ACCESS -> "full-access"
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
      events.addAll(parsePayloadEvents(segment, lastId))
    }
    return events
  }

  private fun parsePayloadEvents(segment: String, lastId: String): List<AiAgentStreamEvent> {
    val root = parseObject(segment) ?: return emptyList()
    val native = parseAdkNativeEvents(root, lastId)
    val frame = frameObject(root)
    if (frame != null) {
      val event = parseAssistantFrame(frame, lastId)
      if (event.kind != AiAgentStreamEvent.Kind.OTHER) {
        if (event.kind == AiAgentStreamEvent.Kind.THINKING && event.text.isEmpty()) {
          val thought = native.filter { it.kind == AiAgentStreamEvent.Kind.THINKING && it.text.isNotEmpty() }
          if (thought.isNotEmpty()) {
            return thought
          }
        }
        return listOf(event)
      }
    }
    if (native.isNotEmpty()) {
      return native
    }
    return if (frame != null) listOf(parseAssistantFrame(frame, lastId)) else emptyList()
  }

  private fun parseAssistantFrame(frame: JsonObject, lastId: String): AiAgentStreamEvent {
    val name = frame.get("header")?.takeIf { it.isJsonObject }?.asJsonObject?.get("name")?.asString.orEmpty()
    val payload = frame.get("payload")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    return when (name) {
      "content" -> {
        val type = payload.get("type")?.asString.orEmpty()
        val kind = when (type) {
          "markdown" -> AiAgentStreamEvent.Kind.MARKDOWN
          "thinking" -> AiAgentStreamEvent.Kind.THINKING
          "tool_call" -> AiAgentStreamEvent.Kind.TOOL_CALL
          "tool_result" -> AiAgentStreamEvent.Kind.TOOL_RESULT
          "tool_approval" -> AiAgentStreamEvent.Kind.TOOL_APPROVAL
          else -> return AiAgentStreamEvent(lastId, AiAgentStreamEvent.Kind.OTHER)
        }
        val ex = parseEx(payload.get("ex"))
        AiAgentStreamEvent(
          lastId = lastId,
          kind = kind,
          itemId = textValue(payload.get("id")),
          text = textValue(payload.get("data")),
          status = if (kind == AiAgentStreamEvent.Kind.TOOL_APPROVAL) {
            stringValue(ex, "status").ifEmpty { payload.get("status")?.asString.orEmpty() }
          }
          else {
            payload.get("status")?.asString.orEmpty()
          },
          toolCallId = stringValue(ex, "toolCallId").ifEmpty { stringValue(ex, "id") },
          toolName = stringValue(ex, "name").ifEmpty { stringValue(ex, "toolName") },
          toolArgs = stringMap(ex.get("args")),
          toolResult = stringMap(ex.get("result")),
        )
      }
      "loading" -> {
        val type = payload.get("type")?.asString.orEmpty()
        if (type != "thinking") {
          AiAgentStreamEvent(lastId, AiAgentStreamEvent.Kind.OTHER)
        }
        else {
          AiAgentStreamEvent(
            lastId = lastId,
            kind = AiAgentStreamEvent.Kind.THINKING_LOADING,
            itemId = textValue(payload.get("id")),
            text = textValue(payload.get("text")).ifEmpty { textValue(payload.get("data")) },
            status = payload.get("status")?.asString.orEmpty(),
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

  private fun parseAdkNativeEvents(root: JsonObject, lastId: String): List<AiAgentStreamEvent> {
    val content = root.get("content")?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyList()
    val parts = content.get("parts")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
    val eventId = root.get("id")?.asString.orEmpty().ifEmpty { "adk-event" }
    val running = root.get("partial")?.asBoolean == true
    val status = if (running) "running" else "finish"
    val events = ArrayList<AiAgentStreamEvent>()
    for (partElement in parts) {
      val part = partElement.takeIf { it.isJsonObject }?.asJsonObject ?: continue
      val text = textValue(part.get("text"))
      if (text.isEmpty()) continue
      val thought = booleanValue(part.get("thought"))
      events.add(
        AiAgentStreamEvent(
          lastId = lastId,
          kind = if (thought) AiAgentStreamEvent.Kind.THINKING else AiAgentStreamEvent.Kind.MARKDOWN,
          itemId = if (thought) "assistant-adk-thinking-$eventId" else "assistant-adk-markdown-$eventId",
          text = text,
          status = status,
        ),
      )
    }
    if (root.get("turnComplete")?.asBoolean == true) {
      events.add(AiAgentStreamEvent(lastId, AiAgentStreamEvent.Kind.FINISH))
    }
    return events
  }

  private fun frameObject(root: JsonObject): JsonObject? {
    val metadata = root.get("customMetadata")?.takeIf { it.isJsonObject }?.asJsonObject
    val nested = jsonObject(metadata?.get("assistantFrame"))
    if (nested != null) {
      return nested
    }
    return if (root.get("header")?.isJsonObject == true) root else null
  }

  private fun jsonObject(element: JsonElement?): JsonObject? {
    if (element == null || element.isJsonNull) return null
    if (element.isJsonObject) return element.asJsonObject
    if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
      return parseObject(element.asString)
    }
    return null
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

  private fun parseEx(element: JsonElement?): JsonObject {
    if (element == null || element.isJsonNull) return JsonObject()
    if (element.isJsonObject) return element.asJsonObject
    if (element.isJsonPrimitive) {
      return parseObject(element.asString) ?: JsonObject()
    }
    return JsonObject()
  }

  private fun stringValue(root: JsonObject, name: String): String = textValue(root.get(name))

  private fun textValue(element: JsonElement?): String {
    if (element == null || element.isJsonNull) return ""
    if (element.isJsonPrimitive) {
      val primitive = element.asJsonPrimitive
      return if (primitive.isString) primitive.asString else primitive.toString()
    }
    if (element.isJsonArray) {
      val parts = ArrayList<String>()
      for (item in element.asJsonArray) {
        val text = textValue(item)
        if (text.isNotEmpty()) {
          parts.add(text)
        }
      }
      return parts.joinToString("")
    }
    if (element.isJsonObject) {
      val obj = element.asJsonObject
      val nested = obj.get("text") ?: obj.get("data") ?: obj.get("content")
      if (nested != null && nested !== element) {
        val text = textValue(nested)
        if (text.isNotEmpty()) {
          return text
        }
      }
    }
    return ""
  }

  private fun booleanValue(element: JsonElement?): Boolean {
    if (element == null || element.isJsonNull) return false
    if (!element.isJsonPrimitive) return false
    val primitive = element.asJsonPrimitive
    if (primitive.isBoolean) return primitive.asBoolean
    if (primitive.isString) return primitive.asString.equals("true", ignoreCase = true)
    return false
  }

  private fun stringMap(element: JsonElement?): Map<String, String> {
    val obj = element?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyMap()
    val result = LinkedHashMap<String, String>()
    for ((key, value) in obj.entrySet()) {
      result[key] = when {
        value == null || value.isJsonNull -> ""
        value.isJsonPrimitive -> value.asString
        else -> value.toString()
      }
    }
    return result
  }
}
