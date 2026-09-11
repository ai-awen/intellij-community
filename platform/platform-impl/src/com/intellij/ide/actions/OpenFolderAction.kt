// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.ide.actions

import com.intellij.icons.AllIcons
import com.intellij.idea.ActionsBundle
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.impl.welcomeScreen.FlatWelcomeFrame
import com.intellij.openapi.wm.impl.welcomeScreen.NewWelcomeScreen
import com.intellij.openapi.wm.impl.welcomeScreen.WelcomeScreenActionsUtil

/**
 * Opens a folder as a project.
 *
 * The file chooser accepts a folder only. [OpenFileAction.doOpenFile] then opens the folder
 * with [com.intellij.ide.impl.ProjectUtil.FolderOpeningMode.AS_PROJECT].
 */
internal open class OpenFolderAction : OpenFileAction() {
  override fun createFileChooserDescriptor(project: Project?, fileToSelect: VirtualFile?): FileChooserDescriptor {
    return FileChooserDescriptorFactory.createSingleFolderDescriptor()
      .withTitle(ActionsBundle.message("action.WelcomeScreen.OpenFolder.text"))
  }

  @Suppress("unused")
  internal class OnWelcomeScreen : OpenFolderAction() {
    override fun update(e: AnActionEvent) {
      val presentation = e.presentation
      if (!NewWelcomeScreen.isNewWelcomeScreen(e)) {
        presentation.isEnabledAndVisible = false
        return
      }

      if (e.getData(WelcomeScreenActionsUtil.NON_MODAL_WELCOME_SCREEN) == true) {
        presentation.icon = AllIcons.Nodes.Folder
      }
      else if (FlatWelcomeFrame.USE_TABBED_WELCOME_SCREEN) {
        presentation.icon = AllIcons.Welcome.Open
        presentation.selectedIcon = AllIcons.Welcome.OpenSelected
      }
      else {
        presentation.icon = AllIcons.Actions.MenuOpen
      }
    }
  }
}
