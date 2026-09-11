// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.testFramework.junit5.TestApplication
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@TestApplication
internal class AiAgentSettingsTest {
  @AfterEach
  fun tearDown() {
    val settings = AiAgentSettings.getInstance()
    settings.baseUrl = ""
    settings.protocol = AiAgentProtocol.OPENAI_COMPATIBLE
    settings.models = emptyList()
    settings.defaultPermission = AiChatPermission.DEFAULT
    settings.defaultModelId = ""
  }

  @Test
  fun `apply stores the host fields`() {
    val settings = AiAgentSettings.getInstance()
    settings.baseUrl = " https://api.example.com/v1 "
    settings.protocol = AiAgentProtocol.ANTHROPIC
    settings.models = listOf(" gpt-4o ", "gpt-4o", "claude-3", "")

    assertEquals("https://api.example.com/v1", settings.baseUrl)
    assertEquals(AiAgentProtocol.ANTHROPIC, settings.protocol)
    assertEquals(listOf("gpt-4o", "claude-3"), settings.models)
  }
}
