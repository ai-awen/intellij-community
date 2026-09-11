// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.ide.ui.UISettings
import com.intellij.testFramework.common.timeoutRunBlocking
import com.intellij.testFramework.junit5.TestApplication
import com.intellij.testFramework.junit5.fixture.projectFixture
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout

@TestApplication
internal class HideToolWindowBarsActivityTest {
  private val project by projectFixture()

  @AfterEach
  fun tearDown() {
    UISettings.getInstance().hideToolStripes = false
  }

  @Test
  @Timeout(30)
  fun `hides tool window stripes`(): Unit = timeoutRunBlocking {
    val settings = UISettings.getInstance()
    settings.hideToolStripes = false

    HideToolWindowBarsActivity().execute(project)

    assertTrue(settings.hideToolStripes)
  }
}
