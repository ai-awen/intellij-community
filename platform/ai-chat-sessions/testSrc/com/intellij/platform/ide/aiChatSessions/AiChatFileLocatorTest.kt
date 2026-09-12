// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.openapi.fileEditor.FileEditorManagerKeys
import com.intellij.testFramework.junit5.TestApplication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@TestApplication
internal class AiChatFileLocatorTest {
  @Test
  fun `resolveFilePath joins a relative path to the working directory`() {
    assertEquals(
      "/work/app/src/Main.kt",
      AiChatFileLocator.resolveFilePath("/work/app", "src/Main.kt"),
    )
  }

  @Test
  fun `resolveFilePath keeps an absolute path`() {
    assertEquals(
      "/tmp/Main.kt",
      AiChatFileLocator.resolveFilePath("/work/app", "/tmp/Main.kt"),
    )
  }

  @Test
  fun `resolveFilePath joins a relative working directory to the project base`() {
    assertEquals(
      "/work/app/src/Main.kt",
      AiChatFileLocator.resolveFilePath("app", "src/Main.kt", "/work"),
    )
  }

  @Test
  fun `resolveFilePath uses the project base when the working directory is empty`() {
    assertEquals(
      "/work/src/Main.kt",
      AiChatFileLocator.resolveFilePath("", "src/Main.kt", "/work"),
    )
  }

  @Test
  fun `resolveFilePath returns null for an empty path`() {
    assertNull(AiChatFileLocator.resolveFilePath("/work/app", "  "))
  }

  @Test
  fun `resolveWorkingDirectory keeps an absolute directory`() {
    assertEquals("/work/app", AiChatFileLocator.resolveWorkingDirectory("/work/app/", "/other"))
  }

  @Test
  fun `resolveWorkingDirectory uses the project base for an empty directory`() {
    assertEquals("/work", AiChatFileLocator.resolveWorkingDirectory("", "/work/"))
  }

  @Test
  fun `a session file forbids a split of the chat tab`() {
    val file = AiChatSessionFile("sample-1", "New chat")
    assertTrue(file.getUserData(FileEditorManagerKeys.FORBID_TAB_SPLIT) == true)
    assertTrue(file.getUserData(FileEditorManagerKeys.FORBID_PREVIEW_TAB) == true)
  }
}
