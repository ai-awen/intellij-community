// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.ListSeparator
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.impl.ExpandableComboAction
import com.intellij.openapi.wm.impl.ListenableToolbarComboButton
import com.intellij.openapi.wm.impl.ToolbarComboButton
import com.intellij.openapi.wm.impl.ToolbarComboButtonModel
import javax.swing.Icon

/**
 * Shows the AI chat sessions of the project in the main toolbar.
 *
 * The button shows the session of the selected editor tab. The popup opens a session, and it starts a new session.
 */
internal class AiChatSessionsToolbarWidgetAction : ExpandableComboAction(), DumbAware {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    val project = e.project
    if (project == null) {
      e.presentation.isEnabledAndVisible = false
      return
    }
    e.presentation.isEnabledAndVisible = true
    e.presentation.icon = AllIcons.Toolwindows.ToolWindowAskAI
    val title = selectedSession(project)?.title ?: AiChatSessionsBundle.message("toolbar.widget.no.session")
    e.presentation.setText(title, false)
  }

  override fun createPopup(event: AnActionEvent): JBPopup? {
    val project = event.project ?: return null
    val items = ArrayList<AiChatPopupItem>()
    items.add(AiChatPopupItem.NewChat)
    AiChatSessionService.getInstance(project).sessions.mapTo(items) { AiChatPopupItem.Open(it) }
    return JBPopupFactory.getInstance().createListPopup(AiChatSessionsPopupStep(project, items))
  }

  override fun createToolbarComboButton(model: ToolbarComboButtonModel): ToolbarComboButton = AiChatSessionsComboButton(model)

  private fun selectedSession(project: Project): AiChatSession? {
    val file = FileEditorManager.getInstance(project).selectedFiles.firstOrNull() as? AiChatSessionFile ?: return null
    return AiChatSessionService.getInstance(project).findById(file.sessionId)
  }
}

/** Repaints the button after a tab change, and after a change of the session list. */
private class AiChatSessionsComboButton(model: ToolbarComboButtonModel) : ListenableToolbarComboButton(model) {
  init {
    isOpaque = false
    accessibleNamePrefix = AiChatSessionsBundle.message("toolbar.widget.accessible.name.prefix")
  }

  override fun installListeners(project: Project?, disposable: Disposable) {
    if (project == null) return
    project.messageBus.connect(disposable).subscribe(FileEditorManagerListener.FILE_EDITOR_MANAGER, object : FileEditorManagerListener {
      override fun selectionChanged(event: FileEditorManagerEvent) {
        updateWidgetAction()
      }
    })
    val service = AiChatSessionService.getInstance(project)
    val listener: () -> Unit = { updateWidgetAction() }
    service.addListener(listener)
    Disposer.register(disposable) { service.removeListener(listener) }
  }
}

private sealed interface AiChatPopupItem {
  object NewChat : AiChatPopupItem

  class Open(val session: AiChatSession) : AiChatPopupItem
}

private class AiChatSessionsPopupStep(
  private val project: Project,
  items: List<AiChatPopupItem>,
) : BaseListPopupStep<AiChatPopupItem>(null, items) {

  override fun getTextFor(value: AiChatPopupItem): String = when (value) {
    AiChatPopupItem.NewChat -> AiChatSessionsBundle.message("toolbar.widget.new.chat")
    is AiChatPopupItem.Open -> value.session.title
  }

  override fun getIconFor(value: AiChatPopupItem): Icon = when (value) {
    AiChatPopupItem.NewChat -> AllIcons.General.Add
    is AiChatPopupItem.Open -> AllIcons.Toolwindows.ToolWindowAskAI
  }

  override fun getSeparatorAbove(value: AiChatPopupItem): ListSeparator? {
    return if (value is AiChatPopupItem.Open && values.indexOf(value) == 1) ListSeparator() else null
  }

  override fun isSpeedSearchEnabled(): Boolean = true

  override fun onChosen(selectedValue: AiChatPopupItem, finalChoice: Boolean): PopupStep<*>? {
    if (!finalChoice) return FINAL_CHOICE
    return doFinalStep {
      val session = when (selectedValue) {
        AiChatPopupItem.NewChat -> {
          AiChatSessionService.getInstance(project).addSession(AiChatSessionsBundle.message("toolbar.widget.new.chat"))
        }
        is AiChatPopupItem.Open -> selectedValue.session
      }
      FileEditorManager.getInstance(project).openFile(AiChatSessionFile(session.id, session.title), true)
    }
  }
}
