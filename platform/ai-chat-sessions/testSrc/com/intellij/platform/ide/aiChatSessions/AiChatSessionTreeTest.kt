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

internal class AiChatSessionTreeTest {
  @Test
  fun `groupSessions puts a session in the longest matching directory`() {
    val app = directory("/work/app", "app")
    val module = directory("/work/app/module", "module")
    val other = directory("/other", "other")
    val inModule = session("in-module", "/work/app/module/src")
    val inApp = session("in-app", "/work/app/foo")
    val unmatched = session("unmatched", "/elsewhere")
    val groups = AiChatSessionTree.groupSessions(
      directories = listOf(app, module, other),
      sessions = listOf(inModule, inApp, unmatched),
      otherDisplayName = "Other",
    )

    assertEquals(listOf("app", "module", "other", "Other"), groups.map { it.directory.displayName })
    assertEquals(listOf("in-app"), groups[0].sessions.map { it.title })
    assertEquals(listOf("in-module"), groups[1].sessions.map { it.title })
    assertEquals(emptyList<String>(), groups[2].sessions.map { it.title })
    assertEquals(listOf("unmatched"), groups[3].sessions.map { it.title })
  }

  @Test
  fun `groupSessions keeps a known directory that has no session`() {
    val groups = AiChatSessionTree.groupSessions(
      directories = listOf(directory("/work/app", "app")),
      sessions = emptyList(),
      otherDisplayName = "Other",
    )

    assertEquals(1, groups.size)
    assertEquals("/work/app", groups[0].directory.path)
    assertEquals(emptyList<AiChatSession>(), groups[0].sessions)
  }

  @Test
  fun `groupSessions skips the Other group when every session matches`() {
    val groups = AiChatSessionTree.groupSessions(
      directories = listOf(directory("/work/app", "app")),
      sessions = listOf(session("one", "/work/app")),
      otherDisplayName = "Other",
    )

    assertEquals(listOf("app"), groups.map { it.directory.displayName })
  }

  @Test
  fun `matchDirectory uses a relative folder name`() {
    val app = directory("/work/app", "app")
    val temp = directory("/tmp/temp", "temp")
    assertEquals(temp, AiChatSessionTree.matchDirectory(listOf(app, temp), "temp"))
    assertEquals(app, AiChatSessionTree.matchDirectory(listOf(app, temp), "app"))
  }

  @Test
  fun `matchDirectory returns null for an empty path`() {
    assertNull(AiChatSessionTree.matchDirectory(listOf(directory("/work/app", "app")), ""))
    assertNull(AiChatSessionTree.matchDirectory(listOf(directory("/work/app", "app")), "   "))
  }

  @Test
  fun `matchDirectory does not treat a sibling path as a child`() {
    val app = directory("/work/app", "app")
    assertNull(AiChatSessionTree.matchDirectory(listOf(app), "/work/app-other"))
  }

  @Test
  fun `normalizePath strips a trailing separator`() {
    assertEquals("/work/app", AiChatSessionTree.normalizePath("/work/app/"))
    assertEquals("/work/app", AiChatSessionTree.normalizePath(" /work/app\\ "))
  }

  @Test
  fun `displayNameOf uses the last segment`() {
    assertEquals("app", AiChatSessionTree.displayNameOf("/work/app"))
    assertEquals("temp", AiChatSessionTree.displayNameOf("temp"))
  }

  @Test
  fun `folderNameOf uses the matched directory name`() {
    val app = directory("/work/app", "app")
    assertEquals("app", AiChatSessionTree.folderNameOf(listOf(app), "/work/app/src"))
    assertEquals("temp", AiChatSessionTree.folderNameOf(listOf(app), "temp"))
    assertNull(AiChatSessionTree.folderNameOf(listOf(app), ""))
  }

  @Test
  fun `groupSessions drops a duplicate directory path`() {
    val groups = AiChatSessionTree.groupSessions(
      directories = listOf(directory("/work/app/", "first"), directory("/work/app", "second")),
      sessions = listOf(session("one", "/work/app")),
      otherDisplayName = "Other",
    )

    assertEquals(1, groups.size)
    assertEquals("first", groups[0].directory.displayName)
    assertEquals(listOf("one"), groups[0].sessions.map { it.title })
  }

  private fun directory(path: String, name: String): AiChatSessionDirectory = AiChatSessionDirectory(path, name)

  private fun session(title: String, workingDirectory: String): AiChatSession {
    return AiChatSession(id = title, title = title, updatedAtMillis = 0, workingDirectory = workingDirectory)
  }
}
