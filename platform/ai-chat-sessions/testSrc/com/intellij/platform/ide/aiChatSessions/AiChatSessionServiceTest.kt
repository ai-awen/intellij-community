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

import com.intellij.testFramework.junit5.TestApplication
import com.intellij.testFramework.junit5.fixture.projectFixture
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@TestApplication
internal class AiChatSessionServiceTest {
  private val project by projectFixture()

  @BeforeEach
  fun setUp() {
    resetDefaults()
    AiChatSessionService.getInstance(project).setSessions(emptyList())
  }

  @AfterEach
  fun tearDown() {
    resetDefaults()
    AiChatSessionService.getInstance(project).setSessions(emptyList())
  }

  @Test
  fun `addSession copies the default permission and model`() {
    val settings = AiAgentSettings.getInstance()
    settings.defaultPermission = AiChatPermission.FULL_ACCESS
    settings.defaultModelId = "gpt-4o"

    val session = AiChatSessionService.getInstance(project).addSession("New chat", "/work")

    assertEquals(AiChatPermission.FULL_ACCESS, session.permission)
    assertEquals("gpt-4o", session.modelId)
    assertEquals(session, AiChatSessionService.getInstance(project).findById(session.id))
  }

  @Test
  fun `updateSessionConfig isolates the permission and the model of one session`() {
    val service = AiChatSessionService.getInstance(project)
    val first = service.addSession("one")
    val second = service.addSession("two")

    service.updateSessionConfig(first.id, AiChatPermission.FULL_ACCESS, "gpt-4o")
    service.updateSessionConfig(second.id, AiChatPermission.DEFAULT, "claude-3")

    assertEquals(AiChatPermission.FULL_ACCESS, service.findById(first.id)?.permission)
    assertEquals("gpt-4o", service.findById(first.id)?.modelId)
    assertEquals(AiChatPermission.DEFAULT, service.findById(second.id)?.permission)
    assertEquals("claude-3", service.findById(second.id)?.modelId)
  }

  @Test
  fun `updateSessionConfig copies the config to a later new session`() {
    val service = AiChatSessionService.getInstance(project)
    val first = service.addSession("one")

    service.updateSessionConfig(first.id, AiChatPermission.FULL_ACCESS, " gpt-4o ")
    val created = service.addSession("two")

    assertEquals(AiChatPermission.FULL_ACCESS, created.permission)
    assertEquals("gpt-4o", created.modelId)
    assertEquals(AiChatPermission.FULL_ACCESS, AiAgentSettings.getInstance().defaultPermission)
    assertEquals("gpt-4o", AiAgentSettings.getInstance().defaultModelId)
    assertNotEquals(first.id, created.id)
  }

  @Test
  fun `rememberDefaults copies the opened session without changing it`() {
    val service = AiChatSessionService.getInstance(project)
    val first = service.addSession("one")
    service.updateSessionConfig(first.id, AiChatPermission.FULL_ACCESS, "gpt-4o")
    val second = service.addSession("two")
    service.updateSessionConfig(second.id, AiChatPermission.DEFAULT, "claude-3")
    val opened = service.findById(first.id)!!

    service.rememberDefaults(opened.permission, opened.modelId)
    val created = service.addSession("three")

    assertEquals(AiChatPermission.FULL_ACCESS, created.permission)
    assertEquals("gpt-4o", created.modelId)
    assertEquals(AiChatPermission.FULL_ACCESS, service.findById(first.id)?.permission)
    assertEquals("gpt-4o", service.findById(first.id)?.modelId)
    assertEquals(AiChatPermission.DEFAULT, service.findById(second.id)?.permission)
    assertEquals("claude-3", service.findById(second.id)?.modelId)
  }

  @Test
  fun `removeSession drops the session from the list`() {
    val service = AiChatSessionService.getInstance(project)
    val first = service.addSession("one")
    val second = service.addSession("two")

    service.removeSession(first.id)

    assertNull(service.findById(first.id))
    assertEquals(second, service.findById(second.id))
    assertEquals(listOf(second.id), service.sessions.map { it.id })
  }

  @Test
  fun `removeSession is a no-op for a missing id`() {
    val service = AiChatSessionService.getInstance(project)
    val first = service.addSession("one")

    service.removeSession("missing")

    assertEquals(listOf(first.id), service.sessions.map { it.id })
  }

  private fun resetDefaults() {
    val settings = AiAgentSettings.getInstance()
    settings.defaultPermission = AiChatPermission.DEFAULT
    settings.defaultModelId = ""
  }
}
