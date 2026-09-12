// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.action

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
import com.intellij.openapi.actionSystem.ActionGroup
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.CustomizedDataContext
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.DataKey
import com.intellij.openapi.actionSystem.DataSink
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.UiDataProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.ui.CollectionListModel
import com.intellij.ui.PopupHandler
import com.intellij.ui.components.JBList
import com.intellij.ui.popup.tree.TreePopupImpl
import com.intellij.ui.treeStructure.filtered.FilteringTreeStructure
import com.intellij.util.ui.UIUtil
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JTree
import javax.swing.event.PopupMenuEvent
import javax.swing.event.PopupMenuListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.TreePath

internal const val AI_CHAT_SESSION_POPUP_PLACE: String = "AiChatSessionPopup"
internal const val AI_CHAT_DELETE_SESSION_ACTION_ID: String = "AiChat.DeleteSession"

internal object AiChatSessionKeys {
  val SESSION: DataKey<AiChatSession> = DataKey.create("AiChatSession")
}

internal fun sessionPopupActions(): ActionGroup {
  val delete = ActionManager.getInstance().getAction(AI_CHAT_DELETE_SESSION_ACTION_ID) ?: AiChatDeleteSessionAction()
  return DefaultActionGroup(delete)
}

/**
 * Shows the session menu on a right click of a list row.
 *
 * The click selects the row first. The menu stays hidden when the click is not on a session.
 */
internal fun installSessionListPopupMenu(list: JBList<AiChatSession>) {
  list.addMouseListener(object : MouseAdapter() {
    override fun mousePressed(e: MouseEvent) {
      if (e.isPopupTrigger) selectListRow(list, e)
    }

    override fun mouseReleased(e: MouseEvent) {
      if (e.isPopupTrigger) selectListRow(list, e)
    }
  })
  PopupHandler.installPopupMenu(list, sessionPopupActions(), AI_CHAT_SESSION_POPUP_PLACE)
}

internal class AiChatSessionList(
  private val project: Project,
  model: CollectionListModel<AiChatSession>,
) : JBList<AiChatSession>(model), UiDataProvider {
  override fun uiDataSnapshot(sink: DataSink) {
    sink[CommonDataKeys.PROJECT] = project
    val session = selectedValue
    if (session != null) {
      sink[AiChatSessionKeys.SESSION] = session
    }
  }
}

/**
 * Shows the session menu on a right click of a session row in the toolbar tree.
 *
 * A directory row has no menu. The session popup stays open until the menu hides.
 */
internal fun installSessionTreePopupMenu(popup: TreePopupImpl) {
  val tree = UIUtil.findComponentOfType(popup.content, JTree::class.java) ?: return
  tree.addMouseListener(object : MouseAdapter() {
    override fun mousePressed(e: MouseEvent) {
      if (e.isPopupTrigger) showTreeSessionMenu(e, tree, popup)
    }

    override fun mouseReleased(e: MouseEvent) {
      if (e.isPopupTrigger) showTreeSessionMenu(e, tree, popup)
    }
  })
}

private fun selectListRow(list: JBList<AiChatSession>, e: MouseEvent) {
  val index = list.locationToIndex(e.point)
  if (index >= 0) {
    list.selectedIndex = index
  }
}

private fun showTreeSessionMenu(e: MouseEvent, tree: JTree, popup: TreePopupImpl) {
  val path = tree.getPathForLocation(e.x, e.y) ?: return
  val session = sessionFromTreePath(path) ?: return
  if (!tree.isShowing) return
  tree.selectionPath = path
  e.consume()
  val menu = ActionManager.getInstance().createActionPopupMenu(AI_CHAT_SESSION_POPUP_PLACE, sessionPopupActions())
  menu.setDataContext {
    CustomizedDataContext.withSnapshot(DataContext.EMPTY_CONTEXT) { sink ->
      sink[AiChatSessionKeys.SESSION] = session
      val project = popup.project
      if (project != null) {
        sink[CommonDataKeys.PROJECT] = project
      }
    }
  }
  val popupMenu = menu.component
  popupMenu.addPopupMenuListener(object : PopupMenuListener {
    override fun popupMenuWillBecomeVisible(event: PopupMenuEvent) = Unit
    override fun popupMenuWillBecomeInvisible(event: PopupMenuEvent) = popup.cancel()
    override fun popupMenuCanceled(event: PopupMenuEvent) = popup.cancel()
  })
  popupMenu.show(tree, e.x, e.y)
}

internal fun sessionFromTreePath(path: TreePath): AiChatSession? {
  val last = path.lastPathComponent
  val userObject = (last as? DefaultMutableTreeNode)?.userObject ?: last
  val delegate = (userObject as? FilteringTreeStructure.FilteringNode)?.delegate ?: userObject
  return (treeElement(delegate) as? AiChatTreeNode.Session)?.session
}

/** Deletes the selected session. The action stays hidden when no session is selected. */
internal class AiChatDeleteSessionAction : AnAction(
  { AiChatSessionsBundle.message("action.AiChat.DeleteSession.text") },
  { AiChatSessionsBundle.message("action.AiChat.DeleteSession.description") },
  AllIcons.General.Remove,
), DumbAware {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabledAndVisible = e.getData(AiChatSessionKeys.SESSION) != null && e.project != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val session = e.getData(AiChatSessionKeys.SESSION) ?: return
    AiChatSessionService.getInstance(project).removeSession(session.id)
  }
}
