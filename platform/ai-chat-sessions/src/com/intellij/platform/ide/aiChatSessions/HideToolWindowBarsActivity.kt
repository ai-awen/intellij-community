// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.ide.ui.UISettings
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.wm.ToolWindowId
import com.intellij.openapi.wm.ToolWindowManager

/**
 * Hides the tool window bars on both sides of the frame, and closes the Project view and the AI chat tool windows.
 *
 * The main toolbar holds the AI chat sessions, so the frame needs no stripe. A saved layout can still keep the
 * Project view or the AI chat tool window open, so the activity closes them. The user can show the stripes again with
 * `View | Appearance | Tool Window Bars`. The next project open hides them again.
 */
internal class HideToolWindowBarsActivity : ProjectActivity {
  override suspend fun execute(project: Project) {
    val settings = UISettings.getInstance()
    val hideStripes = !settings.hideToolStripes
    if (hideStripes) {
      settings.hideToolStripes = true
    }
    val toolWindowManager = ToolWindowManager.getInstance(project)
    toolWindowManager.invokeLater {
      hideToolWindowIfVisible(toolWindowManager, ToolWindowId.PROJECT_VIEW)
      hideToolWindowIfVisible(toolWindowManager, AI_CHAT_TOOL_WINDOW_ID)
      if (hideStripes) {
        settings.fireUISettingsChanged()
      }
    }
  }
}

private fun hideToolWindowIfVisible(toolWindowManager: ToolWindowManager, id: String) {
  toolWindowManager.getToolWindow(id)?.let { toolWindow ->
    if (toolWindow.isVisible) {
      toolWindow.hide()
    }
  }
}
