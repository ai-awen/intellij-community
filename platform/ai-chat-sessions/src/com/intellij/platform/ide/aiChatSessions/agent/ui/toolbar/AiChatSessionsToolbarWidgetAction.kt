// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.ui.toolbar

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
import com.intellij.ide.projectView.PresentationData
import com.intellij.ide.util.treeView.AbstractTreeStructure
import com.intellij.ide.util.treeView.NodeDescriptor
import com.intellij.ide.util.treeView.PresentableNodeDescriptor
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx
import com.intellij.openapi.fileEditor.ex.FileEditorOpenRequest
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseTreePopupStep
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.NlsSafe
import com.intellij.openapi.wm.impl.ExpandableComboAction
import com.intellij.openapi.wm.impl.ListenableToolbarComboButton
import com.intellij.openapi.wm.impl.ToolbarComboButton
import com.intellij.openapi.wm.impl.ToolbarComboButtonModel
import com.intellij.ui.popup.tree.TreePopupImpl
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.tree.TreeUtil
import org.jetbrains.annotations.Nls
import java.awt.event.MouseEvent
import javax.swing.Icon
import javax.swing.JTree

/**
 * Shows the AI chat sessions of the project in the main toolbar.
 *
 * The button shows the session of the selected editor tab. The popup is a tree.
 * Each project directory and each attached content root is a group.
 * The user opens a session, or starts a new session from a directory row.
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
    val session = selectedSession(project)
    if (session == null) {
      e.presentation.setText(AiChatSessionsBundle.message("toolbar.widget.no.session"), false)
      e.presentation.description = null
      return
    }
    val directory = AiChatSessionTree.folderNameOf(sessionDirectories(project), session.workingDirectory)
    val text = if (directory.isNullOrEmpty()) session.title else "${session.title} / $directory"
    e.presentation.setText(text, false)
    e.presentation.description = session.workingDirectory.takeIf { it.isNotEmpty() }
  }

  override fun createPopup(event: AnActionEvent): JBPopup? {
    val project = event.project ?: return null
    val groups = sessionGroups(project)
    val structure = AiChatSessionsTreeStructure(project, groups)
    val step = AiChatSessionsTreePopupStep(project, structure)
    return object : TreePopupImpl(project, null, step, null) {
      override fun afterShow() {
        super.afterShow()
        expandAll()
        installSessionTreePopupMenu(this)
      }

      override fun shouldBeShowing(value: Any?): Boolean {
        if (super.shouldBeShowing(value)) return true
        val parent = (value as? NodeDescriptor<*>)?.parentDescriptor ?: return false
        return super.shouldBeShowing(parent)
      }

      override fun handleSelect(handleFinalChoices: Boolean, e: MouseEvent?) {
        if (e != null) {
          if (e.isPopupTrigger || e.button != MouseEvent.BUTTON1) return
          val tree = e.component as? JTree ?: return
          val path = tree.getPathForLocation(e.x, e.y) ?: return
          if (TreeUtil.isLocationInExpandControl(tree, path, e.x, e.y)) {
            return
          }
        }
        super.handleSelect(handleFinalChoices, e)
      }
    }.apply {
      setMinimumSize(JBUI.size(280, 0))
    }
  }

  override fun createToolbarComboButton(model: ToolbarComboButtonModel): ToolbarComboButton = AiChatSessionsComboButton(model)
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
        val file = event.newFile as? AiChatSessionFile
        if (file != null) {
          AiChatSessionService.getInstance(project).setActiveSession(file.sessionId)
        }
        updateWidgetAction()
      }
    })
    val service = AiChatSessionService.getInstance(project)
    val listener: () -> Unit = { updateWidgetAction() }
    service.addListener(listener)
    Disposer.register(disposable) { service.removeListener(listener) }
  }
}

private fun selectedSession(project: Project): AiChatSession? {
  val file = FileEditorManager.getInstance(project).selectedFiles.firstOrNull() as? AiChatSessionFile ?: return null
  return AiChatSessionService.getInstance(project).findById(file.sessionId)
}

private fun sessionGroups(project: Project): List<AiChatSessionGroup> {
  val groups = AiChatSessionTree.groupSessions(
    directories = sessionDirectories(project),
    sessions = AiChatSessionService.getInstance(project).sessions,
    otherDisplayName = AiChatSessionsBundle.message("toolbar.widget.other.directory"),
  )
  if (groups.isNotEmpty()) return groups
  val fallbackName = project.name.ifEmpty { AiChatSessionsBundle.message("toolbar.widget.other.directory") }
  return listOf(AiChatSessionGroup(AiChatSessionDirectory(path = "", displayName = fallbackName), emptyList()))
}

private fun sessionDirectories(project: Project): List<AiChatSessionDirectory> {
  val directories = LinkedHashMap<String, AiChatSessionDirectory>()
  val basePath = project.basePath
  if (!basePath.isNullOrEmpty()) {
    val path = AiChatSessionTree.normalizePath(basePath)
    directories[path] = AiChatSessionDirectory(path, AiChatSessionTree.displayNameOf(path))
  }
  for (root in ProjectRootManager.getInstance(project).contentRoots) {
    val path = AiChatSessionTree.normalizePath(root.path)
    if (path.isEmpty()) continue
    directories.putIfAbsent(path, AiChatSessionDirectory(path, root.name.ifEmpty { AiChatSessionTree.displayNameOf(path) }))
  }
  return directories.values.toList()
}

internal fun openSession(project: Project, session: AiChatSession) {
  FileEditorManagerEx.getInstanceEx(project).openFile(
    AiChatSessionFile(session.id, session.title),
    FileEditorOpenRequest(reuseOpen = true, requestFocus = true, selectAsCurrent = true),
  )
}

internal sealed interface AiChatTreeNode {
  val title: @Nls String
  val path: String

  class Root : AiChatTreeNode {
    override val title: String = ""
    override val path: String = ""
  }

  class Directory(val group: AiChatSessionGroup) : AiChatTreeNode {
    override val title: String = group.directory.displayName
    override val path: String = group.directory.path
  }

  class Session(val session: AiChatSession) : AiChatTreeNode {
    override val title: String = session.title
    override val path: String = session.workingDirectory
  }
}

private class AiChatSessionsTreeStructure(
  private val project: Project,
  groups: List<AiChatSessionGroup>,
) : AbstractTreeStructure() {
  private val root = AiChatTreeNodeDescriptor(project, null, AiChatTreeNode.Root())
  private val children = HashMap<AiChatTreeNodeDescriptor, Array<NodeDescriptor<*>>>()

  init {
    val directoryNodes = ArrayList<NodeDescriptor<*>>(groups.size)
    for (group in groups) {
      val directoryNode = AiChatTreeNodeDescriptor(project, root, AiChatTreeNode.Directory(group))
      directoryNodes.add(directoryNode)
      val sessionNodes = ArrayList<NodeDescriptor<*>>(group.sessions.size)
      for (session in group.sessions) {
        sessionNodes.add(AiChatTreeNodeDescriptor(project, directoryNode, AiChatTreeNode.Session(session)))
      }
      children[directoryNode] = sessionNodes.toTypedArray()
    }
    children[root] = directoryNodes.toTypedArray()
  }

  override fun getRootElement(): Any = root

  override fun getChildElements(element: Any): Array<Any> {
    val descriptor = element as? AiChatTreeNodeDescriptor ?: return emptyArray()
    @Suppress("UNCHECKED_CAST")
    return (children[descriptor] ?: emptyArray()) as Array<Any>
  }

  override fun isAlwaysLeaf(element: Any): Boolean {
    return (element as? AiChatTreeNodeDescriptor)?.element is AiChatTreeNode.Session
  }

  override fun getParentElement(element: Any): Any? {
    return (element as? NodeDescriptor<*>)?.parentDescriptor
  }

  override fun createDescriptor(element: Any, parentDescriptor: NodeDescriptor<*>?): NodeDescriptor<*> {
    return element as NodeDescriptor<*>
  }

  override fun commit() = Unit

  override fun hasSomethingToCommit(): Boolean = false
}

private class AiChatTreeNodeDescriptor(
  project: Project,
  parentDescriptor: NodeDescriptor<*>?,
  private val node: AiChatTreeNode,
) : PresentableNodeDescriptor<AiChatTreeNode>(project, parentDescriptor) {
  override fun getElement(): AiChatTreeNode = node

  override fun update(presentation: PresentationData) {
    presentation.setIcon(iconFor(node))
    presentation.setPresentableText(node.title)
    if (node is AiChatTreeNode.Directory && node.path.isNotEmpty()) {
      presentation.setLocationString(node.path)
      presentation.tooltip = node.path
    }
  }

  override fun toString(): @NlsSafe String = node.title
}

private class AiChatSessionsTreePopupStep(
  private val project: Project,
  structure: AbstractTreeStructure,
) : BaseTreePopupStep<Any>(project, AiChatSessionsBundle.message("toolbar.widget.popup.title"), structure) {
  override fun isSpeedSearchEnabled(): Boolean = true

  override fun isAutoSelectionEnabled(): Boolean = false

  override fun isSelectable(node: Any, userData: Any?): Boolean {
    val element = treeElement(userData) ?: return false
    return element is AiChatTreeNode.Session || element is AiChatTreeNode.Directory
  }

  override fun hasSubstep(selectedValue: Any?): Boolean = false

  override fun getTextFor(value: Any): String {
    val element = treeElement(value) ?: return value.toString()
    return element.title
  }

  override fun onChosen(selectedValue: Any, finalChoice: Boolean): PopupStep<*>? {
    if (!finalChoice) return FINAL_CHOICE
    val element = treeElement(selectedValue) ?: return FINAL_CHOICE
    return doFinalStep {
      val session = when (element) {
        is AiChatTreeNode.Directory -> {
          AiChatSessionService.getInstance(project).addSession(
            title = AiChatSessionsBundle.message("toolbar.widget.new.chat"),
            workingDirectory = element.path,
          )
        }
        is AiChatTreeNode.Session -> element.session
        else -> return@doFinalStep
      }
      openSession(project, session)
    }
  }
}

internal fun treeElement(value: Any?): AiChatTreeNode? {
  return when (value) {
    is AiChatTreeNode -> value
    is NodeDescriptor<*> -> value.element as? AiChatTreeNode
    else -> null
  }
}

private fun iconFor(node: AiChatTreeNode): Icon = when (node) {
  is AiChatTreeNode.Root -> AllIcons.Nodes.Folder
  is AiChatTreeNode.Directory -> AllIcons.Nodes.Folder
  is AiChatTreeNode.Session -> AllIcons.Toolwindows.ToolWindowAskAI
}
