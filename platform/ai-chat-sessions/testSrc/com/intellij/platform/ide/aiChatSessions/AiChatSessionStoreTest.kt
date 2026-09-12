// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.testFramework.junit5.TestApplication
import com.intellij.testFramework.junit5.fixture.projectFixture
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.io.path.exists

@TestApplication
internal class AiChatSessionStoreTest {
  private val project by projectFixture()

  @BeforeEach
  fun setUp() {
    resetStore()
  }

  @AfterEach
  fun tearDown() {
    resetStore()
  }

  @Test
  fun `replaceMessages writes the session body and the list`() {
    val service = AiChatSessionService.getInstance(project)
    val session = service.addSession("one", "/work")
    val messages = listOf(
      AiChatMessage.Text(AiChatAuthor.USER, "hello"),
      AiChatMessage.Text(AiChatAuthor.ASSISTANT, "hi"),
    )

    service.replaceMessages(session.id, messages)

    val stored = service.findById(session.id)
    assertEquals(messages, stored?.messages)
    assertEquals(session.id, AiChatSessionStore.getInstance(project).records().single().id)
    val json = Files.readString(AiChatSessionBodyStore.directoryOf(project).resolve("${session.id}.json"))
    assertEquals(messages, AiChatSessionCodec.fromJson(json)?.messages)
  }

  @Test
  fun `removeSession deletes the session body`() {
    val service = AiChatSessionService.getInstance(project)
    val session = service.addSession("one")
    service.replaceMessages(session.id, listOf(AiChatMessage.Text(AiChatAuthor.USER, "hello")))
    val path = AiChatSessionBodyStore.directoryOf(project).resolve("${session.id}.json")
    assertTrue(path.exists())

    service.removeSession(session.id)

    assertTrue(service.sessions.isEmpty())
    assertTrue(AiChatSessionStore.getInstance(project).records().isEmpty())
    assertTrue(!path.exists())
  }

  @Test
  fun `a later service instance reads the stored session`() {
    val first = AiChatSessionService.getInstance(project)
    val session = first.addSession("one", "/work")
    val messages = listOf(AiChatMessage.Text(AiChatAuthor.USER, "hello"))
    first.replaceMessages(session.id, messages)

    val restored = AiChatSessionService(project)

    val loaded = restored.findById(session.id)
    assertEquals(session.id, loaded?.id)
    assertEquals("one", loaded?.title)
    assertEquals("/work", loaded?.workingDirectory)
    assertEquals(messages, loaded?.messages)
  }

  private fun resetStore() {
    AiChatSessionStore.getInstance(project).clear()
    AiChatSessionBodyStore(project).deleteAll()
    AiChatSessionService.getInstance(project).setSessions(emptyList())
  }
}
