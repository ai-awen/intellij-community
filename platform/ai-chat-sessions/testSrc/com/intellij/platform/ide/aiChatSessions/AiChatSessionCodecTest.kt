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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

internal class AiChatSessionCodecTest {
  @Test
  fun `round trip keeps every message kind`() {
    val session = sampleSession()

    val restored = AiChatSessionCodec.fromJson(AiChatSessionCodec.toJson(session))

    assertEquals(session, restored)
  }

  @Test
  fun `fromJson skips an unknown message type`() {
    val json = """
      {"id":"one","title":"chat","updatedAtMillis":1,"workingDirectory":"","permission":"DEFAULT","modelId":"","messages":[{"type":"unknown"},{"type":"text","author":"USER","text":"hi"}]}
    """.trimIndent()

    val restored = AiChatSessionCodec.fromJson(json)

    assertEquals(listOf(AiChatMessage.Text(AiChatAuthor.USER, "hi")), restored?.messages)
  }

  @Test
  fun `fromJson returns null for invalid json`() {
    assertNull(AiChatSessionCodec.fromJson("{"))
    assertNull(AiChatSessionCodec.fromJson("{}"))
  }

  private fun sampleSession(): AiChatSession {
    return AiChatSession(
      id = "one",
      title = "chat",
      updatedAtMillis = 42,
      workingDirectory = "/work",
      permission = AiChatPermission.FULL_ACCESS,
      modelId = "gpt-4o",
      messages = listOf(
        AiChatMessage.Text(AiChatAuthor.USER, "hello"),
        AiChatMessage.Thinking(itemId = "t1", text = "think", streaming = false),
        AiChatMessage.FileChange(
          kind = AiChatFileChangeKind.EDITED,
          path = "a.kt",
          addedLines = 1,
          removedLines = 2,
          detail = "diff",
          toolCallId = "call-1",
          approvalId = "ok-1",
          approvalStatus = AiChatApprovalStatus.APPROVED,
          status = AiChatToolStatus.COMPLETED,
        ),
        AiChatMessage.Command(
          commandLine = "ls",
          output = "ok",
          status = AiChatToolStatus.FAILED,
          toolCallId = "call-2",
          approvalId = "ok-2",
          approvalStatus = AiChatApprovalStatus.REJECTED,
        ),
        AiChatMessage.Tool(name = "search", status = AiChatToolStatus.RUNNING, detail = "q"),
      ),
    )
  }
}
