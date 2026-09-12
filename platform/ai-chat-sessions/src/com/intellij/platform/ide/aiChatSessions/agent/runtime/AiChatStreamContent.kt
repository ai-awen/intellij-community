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

/**
 * Merges one assistant turn from protocol frames.
 *
 * Each card keeps its position. Text waits for the preceding thinking, text, and tools to finish.
 */
internal class AiChatStreamContent {
  private val order = ArrayList<String>()
  private val items = LinkedHashMap<String, Item>()
  private val thinkingAliases = HashMap<String, String>()

  fun apply(event: AiAgentStreamEvent) {
    when (event.kind) {
      AiAgentStreamEvent.Kind.MARKDOWN -> applyMarkdown(event)
      AiAgentStreamEvent.Kind.ERROR -> {
        finish()
        applyMarkdown(event.copy(
          itemId = "assistant-error-" + event.lastId,
          text = event.text.ifEmpty { AiChatSessionsBundle.message("editor.error.request.failed") },
          status = "finish",
        ))
      }
      AiAgentStreamEvent.Kind.THINKING, AiAgentStreamEvent.Kind.THINKING_LOADING -> applyThinking(event)
      AiAgentStreamEvent.Kind.TOOL_CALL -> applyToolCall(event)
      AiAgentStreamEvent.Kind.TOOL_RESULT -> applyToolResult(event)
      AiAgentStreamEvent.Kind.TOOL_APPROVAL -> applyToolApproval(event)
      AiAgentStreamEvent.Kind.FINISH -> finish()
      else -> Unit
    }
  }

  fun finish() {
    for ((key, item) in items) {
      items[key] = item.copy(streaming = false)
    }
  }

  fun messages(): List<AiChatMessage> {
    val result = ArrayList<AiChatMessage>()
    var toolsRunning = false
    for (key in order) {
      val item = items[key] ?: continue
      val tool = item.kind == FILE || item.kind == COMMAND || item.kind == TOOL
      if (toolsRunning && !tool) break
      if (item.visible()) {
        result.add(item.toMessage())
      }
      if (item.streaming) {
        if (!tool) break
        toolsRunning = true
      }
    }
    return result
  }

  private fun applyMarkdown(event: AiAgentStreamEvent) {
    val itemId = event.itemId.ifEmpty { "assistant-markdown" }
    upsert(itemKey(itemId, MARKDOWN), itemId, MARKDOWN, event)
  }

  private fun applyToolCall(event: AiAgentStreamEvent) {
    val toolCallId = event.toolCallId.ifEmpty { event.itemId }
    if (toolCallId.isEmpty()) return
    if (isFilesTool(event.toolName)) {
      upsertFile(toolCallId, event.toolArgs, event.toolResult, event.status, running = true)
      return
    }
    if (isTerminalTool(event.toolName)) {
      upsertCommand(toolCallId, event.toolArgs, event.toolResult, event.status, running = true)
      return
    }
    upsertTool(toolCallId, event.toolName, event.status, running = true)
  }

  private fun applyToolResult(event: AiAgentStreamEvent) {
    val toolCallId = event.toolCallId.ifEmpty { event.itemId }
    if (toolCallId.isEmpty()) return
    if (isFilesTool(event.toolName) || items.containsKey(itemKey(toolCallId, FILE))) {
      upsertFile(toolCallId, event.toolArgs, event.toolResult, event.status, running = false)
      return
    }
    if (isTerminalTool(event.toolName) || items.containsKey(itemKey(toolCallId, COMMAND))) {
      upsertCommand(toolCallId, event.toolArgs, event.toolResult, event.status, running = false)
      return
    }
    upsertTool(toolCallId, event.toolName, event.status, running = false)
  }

  private fun applyToolApproval(event: AiAgentStreamEvent) {
    val toolCallId = event.toolCallId.ifEmpty { event.itemId }
    if (toolCallId.isEmpty()) return
    val approval = approvalStatusOf(event.status)
    val running = approval == AiChatApprovalStatus.PENDING || approval == AiChatApprovalStatus.APPROVED
    if (isFilesTool(event.toolName) || items.containsKey(itemKey(toolCallId, FILE))) {
      upsertFile(
        toolCallId = toolCallId,
        args = event.toolArgs,
        result = event.toolResult,
        status = event.status,
        running = running,
        approvalId = toolCallId,
        approvalStatus = approval,
      )
      return
    }
    if (isTerminalTool(event.toolName) || items.containsKey(itemKey(toolCallId, COMMAND))) {
      upsertCommand(
        toolCallId = toolCallId,
        args = event.toolArgs,
        result = event.toolResult,
        status = event.status,
        running = running,
        approvalId = toolCallId,
        approvalStatus = approval,
      )
      return
    }
    upsertTool(toolCallId, event.toolName, event.status, running = running)
  }

  private fun upsertFile(
    toolCallId: String,
    args: Map<String, String>,
    result: Map<String, String>,
    status: String,
    running: Boolean,
    approvalId: String? = null,
    approvalStatus: AiChatApprovalStatus? = null,
  ) {
    val key = itemKey(toolCallId, FILE)
    val existing = items[key]
    val path = result["path"].orEmpty().ifEmpty { args["path"].orEmpty() }.ifEmpty { existing?.path.orEmpty() }
    val action = result["action"].orEmpty().ifEmpty { args["action"].orEmpty() }
    val error = result["error"].orEmpty()
    val nextStatus = when {
      error.isNotEmpty() -> AiChatToolStatus.FAILED
      running -> AiChatToolStatus.RUNNING
      else -> AiChatToolStatus.COMPLETED
    }
    if (existing == null) {
      order.add(key)
    }
    items[key] = Item(
      kind = FILE,
      itemId = toolCallId,
      text = path,
      status = status,
      streaming = running,
      toolName = FILES_TOOL,
      path = path,
      fileKind = fileKindOf(action, args),
      addedLines = intValue(result["addedLines"], existing?.addedLines ?: 0),
      removedLines = intValue(result["removedLines"], existing?.removedLines ?: 0),
      toolStatus = nextStatus,
      approvalId = approvalId ?: existing?.approvalId.orEmpty(),
      approvalStatus = approvalStatus ?: existing?.approvalStatus ?: AiChatApprovalStatus.NONE,
    )
  }

  private fun upsertCommand(
    toolCallId: String,
    args: Map<String, String>,
    result: Map<String, String>,
    status: String,
    running: Boolean,
    approvalId: String? = null,
    approvalStatus: AiChatApprovalStatus? = null,
  ) {
    val key = itemKey(toolCallId, COMMAND)
    val existing = items[key]
    val commandLine = result["command"].orEmpty()
      .ifEmpty { args["command"].orEmpty() }
      .ifEmpty { existing?.commandLine.orEmpty() }
    val output = commandOutputOf(result).ifEmpty { existing?.output.orEmpty() }
    val error = result["error"].orEmpty()
    val nextStatus = when {
      error.isNotEmpty() && !running -> AiChatToolStatus.FAILED
      running -> AiChatToolStatus.RUNNING
      else -> AiChatToolStatus.COMPLETED
    }
    if (existing == null) {
      order.add(key)
    }
    items[key] = Item(
      kind = COMMAND,
      itemId = toolCallId,
      text = commandLine,
      status = status,
      streaming = running,
      toolName = TERMINAL_TOOL,
      commandLine = commandLine,
      output = output,
      toolStatus = nextStatus,
      approvalId = approvalId ?: existing?.approvalId.orEmpty(),
      approvalStatus = approvalStatus ?: existing?.approvalStatus ?: AiChatApprovalStatus.NONE,
    )
  }

  private fun upsertTool(toolCallId: String, name: String, status: String, running: Boolean) {
    val key = itemKey(toolCallId, TOOL)
    val existing = items[key]
    if (existing == null) {
      order.add(key)
    }
    items[key] = Item(
      kind = TOOL,
      itemId = toolCallId,
      text = name.ifEmpty { existing?.text.orEmpty() },
      status = status,
      streaming = running,
      toolName = name.ifEmpty { existing?.toolName.orEmpty() },
      toolStatus = if (running) AiChatToolStatus.RUNNING else AiChatToolStatus.COMPLETED,
    )
  }

  private fun applyThinking(event: AiAgentStreamEvent) {
    val itemId = thinkingItemId(event.itemId)
    val key = itemKey(itemId, THINKING)
    if (event.kind == AiAgentStreamEvent.Kind.THINKING_LOADING && isTerminalStatus(event.status)) {
      val existing = items[key]
      if (existing == null || existing.text.isEmpty()) {
        items.remove(key)
        order.remove(key)
      }
      else {
        items[key] = existing.copy(status = event.status, streaming = false)
      }
      return
    }
    upsert(key, itemId, THINKING, event)
  }

  private fun thinkingItemId(itemId: String): String {
    thinkingAliases[itemId]?.let { return it }
    if (itemId.isNotEmpty()) {
      val currentKey = itemKey(itemId, THINKING)
      if (items.containsKey(currentKey)) {
        return itemId
      }
      val placeholder = items.entries.firstOrNull { (key, item) ->
        key.startsWith("$THINKING:") && item.kind == THINKING && item.text.isEmpty() && item.streaming
      }
      if (placeholder != null) {
        val placeholderItem = placeholder.value
        thinkingAliases[placeholderItem.itemId] = itemId
        items.remove(placeholder.key)
        val index = order.indexOf(placeholder.key)
        if (index >= 0) {
          order[index] = currentKey
        }
        items[currentKey] = placeholderItem.copy(itemId = itemId)
      }
      return itemId
    }
    return itemId.ifEmpty { "assistant-thinking" }
  }

  private fun upsert(key: String, itemId: String, kind: String, event: AiAgentStreamEvent) {
    val existing = items[key]
    val previousText = existing?.text.orEmpty()
    val previousStatus = existing?.status.orEmpty()
    val nextStatus = mergeStatus(previousStatus, event.status)
    val nextText = if (event.kind == AiAgentStreamEvent.Kind.THINKING_LOADING) {
      previousText
    }
    else {
      mergeIncrementalText(previousText, event.text, previousStatus, event.status)
    }
    val streaming = !isTerminalStatus(nextStatus)
    if (existing == null) {
      order.add(key)
    }
    items[key] = Item(kind, itemId, nextText, nextStatus, streaming)
  }

  private data class Item(
    val kind: String,
    val itemId: String,
    val text: String,
    val status: String,
    val streaming: Boolean,
    val toolName: String = "",
    val path: String = "",
    val fileKind: AiChatFileChangeKind = AiChatFileChangeKind.EDITED,
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val commandLine: String = "",
    val output: String = "",
    val toolStatus: AiChatToolStatus = AiChatToolStatus.COMPLETED,
    val approvalId: String = "",
    val approvalStatus: AiChatApprovalStatus = AiChatApprovalStatus.NONE,
  ) {
    fun visible(): Boolean = when (kind) {
      MARKDOWN -> text.isNotEmpty()
      THINKING -> text.isNotEmpty() || streaming
      FILE, COMMAND, TOOL -> true
      else -> false
    }

    fun toMessage(): AiChatMessage = when (kind) {
      THINKING -> AiChatMessage.Thinking(itemId = itemId, text = text, streaming = streaming)
      FILE -> AiChatMessage.FileChange(
        kind = fileKind,
        path = path,
        addedLines = addedLines,
        removedLines = removedLines,
        toolCallId = itemId,
        approvalId = approvalId,
        approvalStatus = approvalStatus,
        status = toolStatus,
      )
      COMMAND -> AiChatMessage.Command(
        commandLine = commandLine.ifEmpty { text },
        output = output,
        status = toolStatus,
        toolCallId = itemId,
        approvalId = approvalId,
        approvalStatus = approvalStatus,
      )
      TOOL -> AiChatMessage.Tool(name = toolName.ifEmpty { text }, status = toolStatus)
      else -> AiChatMessage.Text(AiChatAuthor.ASSISTANT, text)
    }
  }

  companion object {
    const val MARKDOWN: String = "markdown"
    const val THINKING: String = "thinking"
    const val FILE: String = "file"
    const val COMMAND: String = "command"
    const val TOOL: String = "tool"
    const val FILES_TOOL: String = "files"
    const val TERMINAL_TOOL: String = "terminal_exec"
  }
}

internal fun isFilesTool(name: String): Boolean {
  val trimmed = name.trim()
  return trimmed == "files" || trimmed.endsWith("__files") || trimmed.endsWith("/files")
}

internal fun isTerminalTool(name: String): Boolean {
  val trimmed = name.trim()
  return trimmed == "terminal_exec" || trimmed.endsWith("__terminal_exec") || trimmed.endsWith("/terminal_exec")
}

internal fun commandOutputOf(result: Map<String, String>): String {
  val stdout = result["stdout"].orEmpty()
  val stderr = result["stderr"].orEmpty()
  val error = result["error"].orEmpty()
  val parts = ArrayList<String>()
  if (stdout.isNotEmpty()) parts.add(stdout)
  if (stderr.isNotEmpty()) parts.add(stderr)
  if (error.isNotEmpty() && !parts.contains(error)) parts.add(error)
  return parts.joinToString("\n")
}

internal fun fileKindOf(action: String, args: Map<String, String> = emptyMap()): AiChatFileChangeKind {
  return when (action.trim().lowercase()) {
    "read" -> AiChatFileChangeKind.READ
    "create" -> AiChatFileChangeKind.CREATED
    "delete" -> AiChatFileChangeKind.DELETED
    "edit" -> {
      val content = args["content"]
      if (content != null && content.isEmpty()) AiChatFileChangeKind.DELETED else AiChatFileChangeKind.EDITED
    }
    else -> if (args["action"].orEmpty().equals("read", ignoreCase = true)) {
      AiChatFileChangeKind.READ
    }
    else {
      AiChatFileChangeKind.EDITED
    }
  }
}

internal fun approvalStatusOf(status: String): AiChatApprovalStatus = when (status.trim().lowercase()) {
  "pending" -> AiChatApprovalStatus.PENDING
  "approved" -> AiChatApprovalStatus.APPROVED
  "rejected" -> AiChatApprovalStatus.REJECTED
  else -> AiChatApprovalStatus.NONE
}

internal fun intValue(raw: String?, fallback: Int = 0): Int {
  val value = raw?.trim().orEmpty()
  if (value.isEmpty()) return fallback
  return value.toIntOrNull() ?: fallback
}

internal fun itemKey(itemId: String, kind: String): String = "$kind:$itemId"

internal fun isTerminalStatus(status: String): Boolean {
  return status == "finish" ||
         status == "stop" ||
         status == "success" ||
         status == "completed" ||
         status == "error" ||
         status == "failed" ||
         status == "cancel" ||
         status == "cancelled" ||
         status == "timeout"
}

internal fun mergeStatus(previous: String, incoming: String): String {
  if (incoming.isEmpty()) {
    return previous
  }
  if (isTerminalStatus(previous) && !isTerminalStatus(incoming)) {
    return previous
  }
  return incoming
}

internal fun mergeIncrementalText(
  previous: String,
  incoming: String,
  previousStatus: String = "",
  incomingStatus: String = "",
): String {
  if (incoming.isEmpty()) {
    return previous
  }
  if (previous.isEmpty()) {
    return incoming
  }
  if (incoming == previous) {
    if (!isTerminalStatus(previousStatus) && !isTerminalStatus(incomingStatus) && incoming.length == 1) {
      return previous + incoming
    }
    return previous
  }
  if (incoming.startsWith(previous)) {
    return incoming
  }
  if (previous.startsWith(incoming)) {
    return previous
  }
  return previous + incoming
}
