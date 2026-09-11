// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.notification.impl.widget

import com.intellij.notification.ActionCenter
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware

/**
 * Opens the notification log from the main toolbar.
 *
 * The icon carries a badge while the project has a notification. The action gives the notification log a place in the
 * toolbar when the frame hides the tool window bars.
 */
internal class NotificationsToolbarAction : AnAction(), DumbAware {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    val project = e.project
    e.presentation.isEnabledAndVisible = project != null
    if (project == null) return
    e.presentation.icon = IdeNotificationArea.getActionCenterNotificationIcon(ActionCenter.getNotifications(project))
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    ActionCenter.toggleLog(project)
  }
}
