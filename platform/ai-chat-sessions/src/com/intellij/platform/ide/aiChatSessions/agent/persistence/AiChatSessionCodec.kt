// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.persistence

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

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import com.intellij.openapi.diagnostic.thisLogger

internal object AiChatSessionCodec {
  private val LOG = thisLogger()
  private val gson: Gson = GsonBuilder().disableHtmlEscaping().create()

  fun toJson(session: AiChatSession): String {
    val root = JsonObject()
    root.addProperty("id", session.id)
    root.addProperty("title", session.title)
    root.addProperty("updatedAtMillis", session.updatedAtMillis)
    root.addProperty("workingDirectory", session.workingDirectory)
    root.addProperty("permission", session.permission.name)
    root.addProperty("modelId", session.modelId)
    val messages = JsonArray()
    for (message in session.messages) {
      messages.add(messageToJson(message))
    }
    root.add("messages", messages)
    return gson.toJson(root)
  }

  fun fromJson(json: String): AiChatSession? {
    return try {
      val root = JsonParser.parseString(json).asJsonObject
      val id = root.get("id")?.asString.orEmpty()
      if (id.isEmpty()) return null
      AiChatSession(
        id = id,
        title = root.get("title")?.asString.orEmpty(),
        updatedAtMillis = root.get("updatedAtMillis")?.asLong ?: 0L,
        workingDirectory = root.get("workingDirectory")?.asString.orEmpty(),
        messages = messagesFromJson(root.getAsJsonArray("messages")),
        permission = enumValue(root.get("permission")?.asString, AiChatPermission.DEFAULT),
        modelId = root.get("modelId")?.asString.orEmpty(),
      )
    }
    catch (error: JsonSyntaxException) {
      LOG.warn("Cannot parse an AI chat session", error)
      null
    }
    catch (error: IllegalStateException) {
      LOG.warn("Cannot parse an AI chat session", error)
      null
    }
    catch (error: ClassCastException) {
      LOG.warn("Cannot parse an AI chat session", error)
      null
    }
  }

  private fun messagesFromJson(array: JsonArray?): List<AiChatMessage> {
    if (array == null) return emptyList()
    val messages = ArrayList<AiChatMessage>(array.size())
    for (element in array) {
      if (!element.isJsonObject) continue
      val message = messageFromJson(element.asJsonObject) ?: continue
      messages.add(message)
    }
    return messages
  }

  private fun messageToJson(message: AiChatMessage): JsonObject {
    val json = JsonObject()
    when (message) {
      is AiChatMessage.Text -> {
        json.addProperty("type", "text")
        json.addProperty("author", message.author.name)
        json.addProperty("text", message.text)
      }
      is AiChatMessage.Thinking -> {
        json.addProperty("type", "thinking")
        json.addProperty("itemId", message.itemId)
        json.addProperty("text", message.text)
        json.addProperty("streaming", message.streaming)
      }
      is AiChatMessage.FileChange -> {
        json.addProperty("type", "file")
        json.addProperty("kind", message.kind.name)
        json.addProperty("path", message.path)
        json.addProperty("addedLines", message.addedLines)
        json.addProperty("removedLines", message.removedLines)
        json.addProperty("detail", message.detail)
        json.addProperty("toolCallId", message.toolCallId)
        json.addProperty("approvalId", message.approvalId)
        json.addProperty("approvalStatus", message.approvalStatus.name)
        json.addProperty("status", message.status.name)
      }
      is AiChatMessage.Command -> {
        json.addProperty("type", "command")
        json.addProperty("commandLine", message.commandLine)
        json.addProperty("output", message.output)
        json.addProperty("status", message.status.name)
        json.addProperty("toolCallId", message.toolCallId)
        json.addProperty("approvalId", message.approvalId)
        json.addProperty("approvalStatus", message.approvalStatus.name)
      }
      is AiChatMessage.Tool -> {
        json.addProperty("type", "tool")
        json.addProperty("name", message.name)
        json.addProperty("status", message.status.name)
        json.addProperty("detail", message.detail)
      }
    }
    return json
  }

  private fun messageFromJson(json: JsonObject): AiChatMessage? {
    return when (json.get("type")?.asString) {
      "text" -> AiChatMessage.Text(
        author = enumValue(json.get("author")?.asString, AiChatAuthor.ASSISTANT),
        text = json.get("text")?.asString.orEmpty(),
      )
      "thinking" -> AiChatMessage.Thinking(
        itemId = json.get("itemId")?.asString.orEmpty(),
        text = json.get("text")?.asString.orEmpty(),
        streaming = json.get("streaming")?.asBoolean ?: false,
      )
      "file" -> AiChatMessage.FileChange(
        kind = enumValue(json.get("kind")?.asString, AiChatFileChangeKind.EDITED),
        path = json.get("path")?.asString.orEmpty(),
        addedLines = json.get("addedLines")?.asInt ?: 0,
        removedLines = json.get("removedLines")?.asInt ?: 0,
        detail = json.get("detail")?.asString.orEmpty(),
        toolCallId = json.get("toolCallId")?.asString.orEmpty(),
        approvalId = json.get("approvalId")?.asString.orEmpty(),
        approvalStatus = enumValue(json.get("approvalStatus")?.asString, AiChatApprovalStatus.NONE),
        status = enumValue(json.get("status")?.asString, AiChatToolStatus.COMPLETED),
      )
      "command" -> AiChatMessage.Command(
        commandLine = json.get("commandLine")?.asString.orEmpty(),
        output = json.get("output")?.asString.orEmpty(),
        status = enumValue(json.get("status")?.asString, AiChatToolStatus.COMPLETED),
        toolCallId = json.get("toolCallId")?.asString.orEmpty(),
        approvalId = json.get("approvalId")?.asString.orEmpty(),
        approvalStatus = enumValue(json.get("approvalStatus")?.asString, AiChatApprovalStatus.NONE),
      )
      "tool" -> AiChatMessage.Tool(
        name = json.get("name")?.asString.orEmpty(),
        status = enumValue(json.get("status")?.asString, AiChatToolStatus.COMPLETED),
        detail = json.get("detail")?.asString.orEmpty(),
      )
      else -> null
    }
  }

  private inline fun <reified T : Enum<T>> enumValue(name: String?, fallback: T): T {
    if (name.isNullOrEmpty()) return fallback
    return try {
      java.lang.Enum.valueOf(T::class.java, name)
    }
    catch (_: IllegalArgumentException) {
      fallback
    }
  }
}
