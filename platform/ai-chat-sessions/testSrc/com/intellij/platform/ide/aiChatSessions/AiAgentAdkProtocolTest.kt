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

internal class AiAgentAdkProtocolTest {
  @Test
  fun `headers carry the agent settings`() {
    val headers = AiAgentAdkProtocol.headers(
      apiKey = " secret ",
      model = "deepseek-v4-flash-0731",
      baseUrl = "https://ai.gitee.com/v1",
    )
    assertEquals("secret", headers[AiAgentAdkProtocol.HEADER_API_KEY])
    assertEquals("deepseek-v4-flash-0731", headers[AiAgentAdkProtocol.HEADER_MODEL])
    assertEquals("https://ai.gitee.com/v1", headers[AiAgentAdkProtocol.HEADER_BASE_URL])
  }

  @Test
  fun `headers skip empty values`() {
    val headers = AiAgentAdkProtocol.headers(apiKey = "", model = "m", baseUrl = " ")
    assertEquals(mapOf(AiAgentAdkProtocol.HEADER_MODEL to "m"), headers)
  }

  @Test
  fun `stream chat body uses the selected model`() {
    val body = AiAgentAdkProtocol.streamChatBody(
      conversationId = "session-1",
      model = "deepseek-v4-flash-0731",
      messages = listOf("user" to "hello"),
      workingDirectory = "/work/project",
      toolAccessMode = "full-access",
    )
    assertTrue(body.contains("\"conversationId\":\"session-1\""))
    assertTrue(body.contains("\"model\":\"deepseek-v4-flash-0731\""))
    assertTrue(body.contains("\"workingDirectory\":\"/work/project\""))
    assertTrue(body.contains("\"toolAccessMode\":\"full-access\""))
    assertTrue(body.contains("\"role\":\"user\""))
    assertTrue(body.contains("\"content\":\"hello\""))
  }

  @Test
  fun `tool confirmation body carries the decision`() {
    val body = AiAgentAdkProtocol.toolConfirmationBody("task-1", "call-9", true)
    assertTrue(body.contains("\"taskId\":\"task-1\""))
    assertTrue(body.contains("\"confirmationId\":\"call-9\""))
    assertTrue(body.contains("\"confirmed\":true"))
  }

  @Test
  fun `parseTaskId reads the nested data field`() {
    val json = """{"code":200,"msg":"success","data":{"taskId":"task-9","progressTaskId":"task-9"}}"""
    assertEquals("task-9", AiAgentAdkProtocol.parseTaskId(json))
  }

  @Test
  fun `parseNdjsonLine extracts markdown from an ADK event`() {
    val payload = """{"id":"e1","customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"md-1","type":"markdown","status":"running","data":"Hello"}}}}"""
    val line = """{"messageId":"1-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(1, events.size)
    assertEquals(AiAgentStreamEvent.Kind.MARKDOWN, events[0].kind)
    assertEquals("md-1", events[0].itemId)
    assertEquals("Hello", events[0].text)
    assertEquals("1-0", events[0].lastId)
  }

  @Test
  fun `parseNdjsonLine extracts thinking from an ADK event`() {
    val payload = """{"id":"e1","customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"th-1","type":"thinking","status":"running","data":"Let me think"}}}}"""
    val line = """{"messageId":"1-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(1, events.size)
    assertEquals(AiAgentStreamEvent.Kind.THINKING, events[0].kind)
    assertEquals("th-1", events[0].itemId)
    assertEquals("Let me think", events[0].text)
    assertEquals("running", events[0].status)
  }

  @Test
  fun `parseNdjsonLine extracts thinking from a nested data object`() {
    val payload = """{"id":"e1","customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"th-2","type":"thinking","status":"running","data":{"text":"Let me inspect"}}}}}"""
    val line = """{"messageId":"1-2","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.THINKING, events[0].kind)
    assertEquals("th-2", events[0].itemId)
    assertEquals("Let me inspect", events[0].text)
  }

  @Test
  fun `parseNdjsonLine prefers native thought text over an empty thinking frame`() {
    val payload = """{"id":"evt-2","content":{"parts":[{"text":"Let me inspect","thought":true}]},"partial":true,"customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"th-empty","type":"thinking","status":"running","data":""}}}}"""
    val line = """{"messageId":"6-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.THINKING, events[0].kind)
    assertEquals("Let me inspect", events[0].text)
  }

  @Test
  fun `parseNdjsonLine extracts thinking from an ADK native thought part`() {
    val payload = """{"id":"evt-1","content":{"parts":[{"text":"Let me plan","thought":true}]},"partial":true}"""
    val line = """{"messageId":"5-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(1, events.size)
    assertEquals(AiAgentStreamEvent.Kind.THINKING, events[0].kind)
    assertEquals("assistant-adk-thinking-evt-1", events[0].itemId)
    assertEquals("Let me plan", events[0].text)
    assertEquals("running", events[0].status)
  }

  @Test
  fun `parseNdjsonLine extracts a thinking loading frame`() {
    val payload = """{"header":{"name":"loading"},"payload":{"id":"th-1","type":"thinking","status":"start","text":"Thinking"}}"""
    val line = """{"messageId":"1-1","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.THINKING_LOADING, events[0].kind)
    assertEquals("th-1", events[0].itemId)
    assertEquals("start", events[0].status)
  }

  @Test
  fun `parseNdjsonLine extracts a finish control frame`() {
    val payload = """{"header":{"name":"control"},"payload":{"processControl":"Finish"}}"""
    val line = """{"messageId":"2-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.FINISH, events[0].kind)
  }

  @Test
  fun `parseNdjsonLine extracts a files tool call`() {
    val ex = """{"toolCallId":"call-1","name":"files","args":{"action":"edit","path":"src/App.kt"}}"""
    val payload = """{"id":"e1","customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"assistant-tool-call-call-1-files","type":"tool_call","status":"finish","data":"","ex":${ex.jsonValue()}}}}}"""
    val line = """{"messageId":"3-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.TOOL_CALL, events[0].kind)
    assertEquals("call-1", events[0].toolCallId)
    assertEquals("files", events[0].toolName)
    assertEquals("edit", events[0].toolArgs["action"])
    assertEquals("src/App.kt", events[0].toolArgs["path"])
  }

  @Test
  fun `parseNdjsonLine extracts a files tool result`() {
    val ex = """{"toolCallId":"call-1","name":"files","result":{"path":"src/App.kt","action":"create","addedLines":2,"removedLines":0}}"""
    val payload = """{"id":"e1","customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"assistant-tool-result-call-1-files","type":"tool_result","status":"finish","data":"","ex":${ex.jsonValue()}}}}}"""
    val line = """{"messageId":"3-1","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.TOOL_RESULT, events[0].kind)
    assertEquals("create", events[0].toolResult["action"])
    assertEquals("2", events[0].toolResult["addedLines"])
  }

  @Test
  fun `parseNdjsonLine extracts a pending files approval`() {
    val ex = """{"id":"call-1","toolCallId":"call-1","toolName":"files","args":{"action":"read","path":"a.txt"},"status":"pending"}"""
    val payload = """{"id":"e1","customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"assistant-tool-approval-call-1-files","type":"tool_approval","status":"running","data":"","ex":${ex.jsonValue()}}}}}"""
    val line = """{"messageId":"3-2","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.TOOL_APPROVAL, events[0].kind)
    assertEquals("pending", events[0].status)
    assertEquals("files", events[0].toolName)
    assertEquals("a.txt", events[0].toolArgs["path"])
  }

  @Test
  fun `parseNdjsonLine extracts a terminal tool call`() {
    val ex = """{"toolCallId":"call-9","name":"terminal_exec","args":{"command":"ls src"}}"""
    val payload = """{"id":"e1","customMetadata":{"assistantFrame":{"header":{"name":"content"},"payload":{"id":"assistant-tool-call-call-9-terminal_exec","type":"tool_call","status":"finish","data":"","ex":${ex.jsonValue()}}}}}"""
    val line = """{"messageId":"4-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.TOOL_CALL, events[0].kind)
    assertEquals("call-9", events[0].toolCallId)
    assertEquals("terminal_exec", events[0].toolName)
    assertEquals("ls src", events[0].toolArgs["command"])
  }

  @Test
  fun `toolAccessModeOf maps the session permission`() {
    assertEquals("default", AiAgentAdkProtocol.toolAccessModeOf(AiChatPermission.DEFAULT))
    assertEquals("full-access", AiAgentAdkProtocol.toolAccessModeOf(AiChatPermission.FULL_ACCESS))
  }

  private fun String.jsonString(): String {
    val escaped = replace("\\", "\\\\").replace("\"", "\\\"")
    return "\"$escaped\\n\""
  }

  private fun String.jsonValue(): String {
    val escaped = replace("\\", "\\\\").replace("\"", "\\\"")
    return "\"$escaped\""
  }
}
