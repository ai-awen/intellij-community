// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class AiChatStreamContentTest {
  @Test
  fun `keeps an error between content frames after Finish`() {
    val content = AiChatStreamContent()
    content.apply(AiAgentStreamEvent("1-0", AiAgentStreamEvent.Kind.MARKDOWN, itemId = "first", text = "Before", status = "finish"))
    content.apply(AiAgentStreamEvent("2-0", AiAgentStreamEvent.Kind.ERROR, text = "Model error"))
    content.apply(AiAgentStreamEvent("3-0", AiAgentStreamEvent.Kind.MARKDOWN, itemId = "last", text = "After", status = "finish"))
    content.finish()
    assertEquals(listOf("Before", "Model error", "After"), content.messages().map { (it as AiChatMessage.Text).text })
  }

  @Test
  fun `thinking stays out of the markdown card`() {
    val content = AiChatStreamContent()
    content.apply(thinking("th-1", "running", "Let me think"))
    content.apply(markdown("md-1", "running", "Final answer"))
    content.finish()

    val messages = content.messages()
    assertEquals(2, messages.size)
    val thinking = messages[0] as AiChatMessage.Thinking
    val text = messages[1] as AiChatMessage.Text
    assertEquals("th-1", thinking.itemId)
    assertEquals("Let me think", thinking.text)
    assertEquals(false, thinking.streaming)
    assertEquals(AiChatAuthor.ASSISTANT, text.author)
    assertEquals("Final answer", text.text)
  }

  @Test
  fun `keeps tools between text frames in stream order`() {
    val content = AiChatStreamContent()
    content.apply(markdown("md-1", "finish", "Before"))
    content.apply(
      AiAgentStreamEvent(
        lastId = "2-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        toolCallId = "call-1",
        toolName = "terminal_exec",
        toolArgs = mapOf("command" to "pwd"),
      ),
    )
    content.apply(markdown("md-2", "finish", "After"))
    assertEquals(2, content.messages().size)
    content.apply(
      AiAgentStreamEvent(
        lastId = "2-1",
        kind = AiAgentStreamEvent.Kind.TOOL_RESULT,
        toolCallId = "call-1",
        toolName = "terminal_exec",
        toolResult = mapOf("command" to "pwd", "stdout" to "/work"),
      ),
    )

    val messages = content.messages()
    assertEquals(3, messages.size)
    assertTrue(messages[0] is AiChatMessage.Text)
    assertTrue(messages[1] is AiChatMessage.Command)
    assertTrue(messages[2] is AiChatMessage.Text)
    assertEquals("Before", (messages[0] as AiChatMessage.Text).text)
    assertEquals("pwd", (messages[1] as AiChatMessage.Command).commandLine)
    assertEquals("After", (messages[2] as AiChatMessage.Text).text)
  }

  @Test
  fun `thinking loading start stays visible until content arrives`() {
    val content = AiChatStreamContent()
    content.apply(thinkingLoading("th-1", "start"))
    val messages = content.messages()
    assertEquals(1, messages.size)
    val thinking = messages[0] as AiChatMessage.Thinking
    assertEquals("", thinking.text)
    assertTrue(thinking.streaming)
  }

  @Test
  fun `loading and thinking frames share one card`() {
    val content = AiChatStreamContent()
    content.apply(thinkingLoading("assistant-stream-loading", "start"))
    content.apply(thinking("assistant-thinking", "running", "Let me plan"))
    val thinking = content.messages().single() as AiChatMessage.Thinking
    assertEquals("Let me plan", thinking.text)
    assertTrue(thinking.streaming)
  }

  @Test
  fun `keeps later thinking after tools`() {
    val content = AiChatStreamContent()
    content.apply(thinking("th-1", "finish", "Plan"))
    content.apply(
      AiAgentStreamEvent(
        lastId = "2-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        toolCallId = "call-1",
        toolName = "terminal_exec",
        toolArgs = mapOf("command" to "pwd"),
      ),
    )
    content.apply(markdown("md-1", "finish", "Result"))
    content.apply(thinking("th-2", "finish", "Review"))
    assertEquals(2, content.messages().size)
    content.apply(tool("call-1", AiAgentStreamEvent.Kind.TOOL_RESULT))

    assertEquals(
      listOf(AiChatMessage.Thinking::class, AiChatMessage.Command::class, AiChatMessage.Text::class, AiChatMessage.Thinking::class),
      content.messages().map { it::class },
    )
  }

  @Test
  fun `waits for thinking before showing text and tools`() {
    val content = AiChatStreamContent()
    content.apply(thinking("th-1", "running", "Plan"))
    content.apply(markdown("md-1", "finish", "Answer"))
    content.apply(
      AiAgentStreamEvent(
        lastId = "2-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        toolCallId = "call-1",
        toolName = "terminal_exec",
        toolArgs = mapOf("command" to "pwd"),
      ),
    )
    assertEquals(1, content.messages().size)

    content.apply(thinking("th-1", "finish", "Plan complete"))
    assertEquals(
      listOf(AiChatMessage.Thinking::class, AiChatMessage.Text::class, AiChatMessage.Command::class),
      content.messages().map { it::class },
    )
  }

  @Test
  fun `updates hidden cards before showing the next stage`() {
    val content = AiChatStreamContent()
    content.apply(thinking("th-1", "running", "Plan"))
    content.apply(markdown("md-1", "running", "Before"))
    content.apply(tool("call-1"))
    content.apply(tool("call-1", AiAgentStreamEvent.Kind.TOOL_RESULT).copy(toolResult = mapOf("stdout" to "/work")))
    content.apply(markdown("md-2", "finish", "After"))
    assertEquals(1, content.messages().size)

    content.apply(thinking("th-1", "finish", "Plan complete"))
    assertEquals(2, content.messages().size)
    content.apply(markdown("md-1", "finish", "Before the tool"))

    val messages = content.messages()
    assertEquals(4, messages.size)
    assertEquals("Before the tool", (messages[1] as AiChatMessage.Text).text)
    assertEquals("/work", (messages[2] as AiChatMessage.Command).output)
    assertEquals(AiChatToolStatus.COMPLETED, (messages[2] as AiChatMessage.Command).status)
    assertEquals("After", (messages[3] as AiChatMessage.Text).text)
  }

  @Test
  fun `parallel tools keep call order and expose approvals before all tools finish`() {
    val content = AiChatStreamContent()
    content.apply(tool("call-1"))
    content.apply(tool("call-2"))
    content.apply(tool("call-2", AiAgentStreamEvent.Kind.TOOL_APPROVAL).copy(status = "pending"))
    content.apply(thinking("th-2", "finish", "Review"))
    content.apply(markdown("md-2", "finish", "Answer"))
    assertEquals(listOf("call-1", "call-2"), content.messages().map { (it as AiChatMessage.Command).toolCallId })
    assertEquals(AiChatApprovalStatus.PENDING, (content.messages()[1] as AiChatMessage.Command).approvalStatus)

    content.apply(tool("call-2", AiAgentStreamEvent.Kind.TOOL_RESULT))
    assertEquals(2, content.messages().size)
    content.apply(tool("call-1", AiAgentStreamEvent.Kind.TOOL_RESULT))
    assertEquals(
      listOf(AiChatMessage.Command::class, AiChatMessage.Command::class, AiChatMessage.Thinking::class, AiChatMessage.Text::class),
      content.messages().map { it::class },
    )
  }

  @Test
  fun `approved tools still block text until the result arrives`() {
    for (name in listOf("files", "terminal_exec", "lookup")) {
      val content = AiChatStreamContent()
      content.apply(tool("call-1").copy(toolName = name))
      content.apply(markdown("md-1", "finish", "Answer"))
      content.apply(tool("call-1", AiAgentStreamEvent.Kind.TOOL_APPROVAL).copy(toolName = name, status = "approved"))
      assertEquals(1, content.messages().size, name)
      content.apply(tool("call-1", AiAgentStreamEvent.Kind.TOOL_RESULT).copy(toolName = name))
      assertEquals("Answer", (content.messages()[1] as AiChatMessage.Text).text, name)
    }
  }

  @Test
  fun `waits for each thinking card to finish`() {
    val content = AiChatStreamContent()
    content.apply(thinking("th-1", "running", "Plan"))
    content.apply(thinking("th-2", "running", "Check"))
    content.apply(markdown("md-1", "finish", "Answer"))
    content.apply(thinking("th-2", "finish", "Check complete"))
    assertEquals(1, content.messages().size)
    content.apply(thinking("th-1", "finish", "Plan complete"))
    assertEquals(3, content.messages().size)
  }

  @Test
  fun `loading finish closes the renamed thinking card`() {
    val content = AiChatStreamContent()
    content.apply(thinkingLoading("loading", "start"))
    content.apply(thinking("th-1", "running", "Plan"))
    content.apply(markdown("md-1", "finish", "Answer"))
    content.apply(thinkingLoading("loading", "finish"))
    assertEquals(2, content.messages().size)
    assertEquals(false, (content.messages()[0] as AiChatMessage.Thinking).streaming)
    content.apply(thinking("th-1", "running", "Plan"))
    assertEquals(2, content.messages().size)
  }

  @Test
  fun `finish releases content without individual completion frames`() {
    val content = AiChatStreamContent()
    content.apply(thinkingLoading("th-1", "start"))
    content.apply(markdown("md-1", "running", "Before"))
    content.apply(tool("call-1"))
    content.apply(markdown("md-2", "running", "After"))
    assertEquals(1, content.messages().size)
    content.apply(AiAgentStreamEvent("9-0", AiAgentStreamEvent.Kind.FINISH))
    assertEquals(
      listOf(AiChatMessage.Text::class, AiChatMessage.Command::class, AiChatMessage.Text::class),
      content.messages().map { it::class },
    )
    val messages = content.messages()
    content.finish()
    assertEquals(messages, content.messages())
  }

  @Test
  fun `error releases content while thinking streams`() {
    val content = AiChatStreamContent()
    content.apply(thinking("th-1", "running", "Plan"))
    content.apply(markdown("md-1", "running", "Partial answer"))
    content.apply(AiAgentStreamEvent("9-0", AiAgentStreamEvent.Kind.ERROR, text = "Model error"))
    assertEquals(3, content.messages().size)
    assertEquals(false, (content.messages()[0] as AiChatMessage.Thinking).streaming)
    assertEquals("Model error", (content.messages()[2] as AiChatMessage.Text).text)
  }

  @Test
  fun `empty thinking loading finish drops the placeholder`() {
    val content = AiChatStreamContent()
    content.apply(thinkingLoading("th-1", "start"))
    content.apply(thinkingLoading("th-1", "finish"))
    assertTrue(content.messages().isEmpty())
  }

  @Test
  fun `incremental thinking text merges by prefix`() {
    val content = AiChatStreamContent()
    content.apply(thinking("th-1", "running", "Let"))
    content.apply(thinking("th-1", "running", "Let me"))
    val streaming = content.messages().single() as AiChatMessage.Thinking
    assertEquals("Let me", streaming.text)
    assertTrue(streaming.streaming)
    content.apply(thinking("th-1", "finish", "Let me think"))
    val finished = content.messages().single() as AiChatMessage.Thinking
    assertEquals("Let me think", finished.text)
    assertEquals(false, finished.streaming)
  }

  @Test
  fun `history messages skip thinking`() {
    val messages = listOf(
      AiChatMessage.Text(AiChatAuthor.USER, "hello"),
      AiChatMessage.Thinking("th-1", "private thought", streaming = false),
      AiChatMessage.Text(AiChatAuthor.ASSISTANT, "Final answer"),
    )
    assertEquals(
      listOf("user" to "hello", "assistant" to "Final answer"),
      historyMessages(messages),
    )
  }

  @Test
  fun `files tool call becomes a file card`() {
    val content = AiChatStreamContent()
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        itemId = "assistant-tool-call-call-1-files",
        toolCallId = "call-1",
        toolName = "files",
        toolArgs = mapOf("action" to "edit", "path" to "src/App.kt", "content" to "fun main() {}"),
      ),
    )
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-1",
        kind = AiAgentStreamEvent.Kind.TOOL_RESULT,
        toolCallId = "call-1",
        toolName = "files",
        toolResult = mapOf("path" to "src/App.kt", "action" to "create", "addedLines" to "1", "removedLines" to "0"),
      ),
    )
    content.finish()
    val file = content.messages().single() as AiChatMessage.FileChange
    assertEquals(AiChatFileChangeKind.CREATED, file.kind)
    assertEquals("src/App.kt", file.path)
    assertEquals(1, file.addedLines)
    assertEquals(0, file.removedLines)
    assertEquals("", file.detail)
    assertEquals(AiChatApprovalStatus.NONE, file.approvalStatus)
  }

  @Test
  fun `empty edit content is a delete card`() {
    val content = AiChatStreamContent()
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        toolCallId = "call-2",
        toolName = "files",
        toolArgs = mapOf("action" to "edit", "path" to "gone.txt", "content" to ""),
      ),
    )
    val file = content.messages().single() as AiChatMessage.FileChange
    assertEquals(AiChatFileChangeKind.DELETED, file.kind)
    assertEquals("gone.txt", file.path)
  }

  @Test
  fun `files approval stays pending on the same card`() {
    val content = AiChatStreamContent()
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        toolCallId = "call-3",
        toolName = "files",
        toolArgs = mapOf("action" to "read", "path" to "notes.txt"),
      ),
    )
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-1",
        kind = AiAgentStreamEvent.Kind.TOOL_APPROVAL,
        itemId = "assistant-tool-approval-call-3-files",
        status = "pending",
        toolCallId = "call-3",
        toolName = "files",
        toolArgs = mapOf("action" to "read", "path" to "notes.txt"),
      ),
    )
    val file = content.messages().single() as AiChatMessage.FileChange
    assertEquals(AiChatFileChangeKind.READ, file.kind)
    assertEquals("notes.txt", file.path)
    assertEquals("call-3", file.approvalId)
    assertEquals(AiChatApprovalStatus.PENDING, file.approvalStatus)
  }

  @Test
  fun `fileNameOf uses the last path segment`() {
    assertEquals("App.kt", fileNameOf("src/App.kt"))
    assertEquals("notes.txt", fileNameOf("/work/notes.txt"))
  }

  @Test
  fun `terminal tool call becomes a command card`() {
    val content = AiChatStreamContent()
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        toolCallId = "call-9",
        toolName = "terminal_exec",
        toolArgs = mapOf("command" to "ls src"),
      ),
    )
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-1",
        kind = AiAgentStreamEvent.Kind.TOOL_RESULT,
        toolCallId = "call-9",
        toolName = "terminal_exec",
        toolResult = mapOf("command" to "ls src", "stdout" to "App.kt\n", "stderr" to "", "exitCode" to "0"),
      ),
    )
    content.finish()
    val command = content.messages().single() as AiChatMessage.Command
    assertEquals("ls src", command.commandLine)
    assertEquals("App.kt\n", command.output)
    assertEquals(AiChatToolStatus.COMPLETED, command.status)
    assertEquals(AiChatApprovalStatus.NONE, command.approvalStatus)
  }

  @Test
  fun `terminal approval stays pending on the same card`() {
    val content = AiChatStreamContent()
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-0",
        kind = AiAgentStreamEvent.Kind.TOOL_CALL,
        toolCallId = "call-8",
        toolName = "terminal_exec",
        toolArgs = mapOf("command" to "pwd"),
      ),
    )
    content.apply(
      AiAgentStreamEvent(
        lastId = "1-1",
        kind = AiAgentStreamEvent.Kind.TOOL_APPROVAL,
        status = "pending",
        toolCallId = "call-8",
        toolName = "terminal_exec",
        toolArgs = mapOf("command" to "pwd"),
      ),
    )
    val command = content.messages().single() as AiChatMessage.Command
    assertEquals("pwd", command.commandLine)
    assertEquals("call-8", command.approvalId)
    assertEquals(AiChatApprovalStatus.PENDING, command.approvalStatus)
    assertEquals(AiChatToolStatus.RUNNING, command.status)
  }

  private fun thinking(id: String, status: String, data: String): AiAgentStreamEvent {
    return AiAgentStreamEvent(
      lastId = "1-0",
      kind = AiAgentStreamEvent.Kind.THINKING,
      itemId = id,
      text = data,
      status = status,
    )
  }

  private fun tool(id: String, kind: AiAgentStreamEvent.Kind = AiAgentStreamEvent.Kind.TOOL_CALL): AiAgentStreamEvent {
    return AiAgentStreamEvent(
      lastId = "2-0",
      kind = kind,
      toolCallId = id,
      toolName = "terminal_exec",
      toolArgs = mapOf("command" to "pwd"),
    )
  }

  private fun thinkingLoading(id: String, status: String): AiAgentStreamEvent {
    return AiAgentStreamEvent(
      lastId = "1-0",
      kind = AiAgentStreamEvent.Kind.THINKING_LOADING,
      itemId = id,
      status = status,
    )
  }

  private fun markdown(id: String, status: String, data: String): AiAgentStreamEvent {
    return AiAgentStreamEvent(
      lastId = "1-0",
      kind = AiAgentStreamEvent.Kind.MARKDOWN,
      itemId = id,
      text = data,
      status = status,
    )
  }
}
