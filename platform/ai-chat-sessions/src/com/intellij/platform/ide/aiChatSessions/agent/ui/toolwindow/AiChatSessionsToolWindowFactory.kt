// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.ui.toolwindow

import com.intellij.platform.ide.aiChatSessions.AiChatSessionsBundle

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

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.CollectionListModel
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.components.BorderLayoutPanel
import java.awt.event.MouseEvent
import javax.swing.ListSelectionModel

/** The tool window id. The stripe title comes from the `toolwindow.stripe.AI_Chat` key. */
internal const val AI_CHAT_TOOL_WINDOW_ID: String = "AI Chat"

/**
 * Builds the AI chat session list in the tool window.
 */
internal class AiChatSessionsToolWindowFactory : ToolWindowFactory, DumbAware {
  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    val panel = AiChatSessionsPanel(project)
    val content = ContentFactory.getInstance().createContent(panel, null, false)
    content.isCloseable = false
    content.setDisposer(panel)
    toolWindow.contentManager.addContent(content)
  }
}

/**
 * The session list. A double click on a row opens the session in an editor tab.
 */
private class AiChatSessionsPanel(private val project: Project) : BorderLayoutPanel(), Disposable {
  private val service = AiChatSessionService.getInstance(project)
  private val model = CollectionListModel<AiChatSession>()
  private val list = AiChatSessionList(project, model)
  private val serviceListener: () -> Unit = { refresh() }

  init {
    list.selectionMode = ListSelectionModel.SINGLE_SELECTION
    list.emptyText.text = AiChatSessionsBundle.message("tool.window.empty.text")
    list.cellRenderer = SimpleListCellRenderer.create { label, session, _ ->
      label.text = session.title
      label.icon = AllIcons.Toolwindows.ToolWindowAskAI
    }

    object : DoubleClickListener() {
      override fun onDoubleClick(event: MouseEvent): Boolean {
        val session = list.selectedValue ?: return false
        openSession(session)
        return true
      }
    }.installOn(list)
    installSessionListPopupMenu(list)

    addToCenter(ScrollPaneFactory.createScrollPane(list, true))
    refresh()
    service.addListener(serviceListener)
  }

  private fun openSession(session: AiChatSession) {
    openSession(project, session)
  }

  private fun refresh() {
    model.replaceAll(service.sessions)
  }

  override fun dispose() {
    service.removeListener(serviceListener)
  }
}
