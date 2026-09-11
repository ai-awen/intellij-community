// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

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
    )
    assertTrue(body.contains("\"conversationId\":\"session-1\""))
    assertTrue(body.contains("\"model\":\"deepseek-v4-flash-0731\""))
    assertTrue(body.contains("\"role\":\"user\""))
    assertTrue(body.contains("\"content\":\"hello\""))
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
  fun `parseNdjsonLine extracts a finish control frame`() {
    val payload = """{"header":{"name":"control"},"payload":{"processControl":"Finish"}}"""
    val line = """{"messageId":"2-0","payload":${payload.jsonString()}}"""
    val events = AiAgentAdkProtocol.parseNdjsonLine(line)
    assertEquals(AiAgentStreamEvent.Kind.FINISH, events[0].kind)
  }

  private fun String.jsonString(): String {
    val escaped = replace("\\", "\\\\").replace("\"", "\\\"")
    return "\"$escaped\\n\""
  }
}
