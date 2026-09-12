// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.navigation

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

import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx
import com.intellij.openapi.fileEditor.ex.FileEditorOpenMode
import com.intellij.openapi.fileEditor.ex.FileEditorOpenRequest
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.io.OSAgnosticPathUtil
import com.intellij.openapi.vfs.LocalFileSystem
import org.jetbrains.annotations.VisibleForTesting

/**
 * Opens a project file from a chat card in the current editor layout.
 *
 * The file opens in the current editor area.
 * The file reuses an open tab when one exists.
 */
internal object AiChatFileLocator {
  /**
   * Resolves [path] against [workingDirectory] and [projectBasePath].
   *
   * An absolute [path] stays unchanged. A relative [path] joins the resolved working directory.
   */
  @VisibleForTesting
  fun resolveFilePath(workingDirectory: String, path: String, projectBasePath: String? = null): String? {
    val filePath = AiChatSessionTree.normalizePath(path)
    if (filePath.isEmpty()) return null
    if (OSAgnosticPathUtil.isAbsolute(filePath)) return filePath
    val root = resolveWorkingDirectory(workingDirectory, projectBasePath)
    if (root.isEmpty()) return filePath
    return "$root/$filePath"
  }

  /**
   * Returns the absolute working directory of a session.
   *
   * A relative directory joins [projectBasePath]. An empty directory uses [projectBasePath].
   */
  @VisibleForTesting
  fun resolveWorkingDirectory(workingDirectory: String, projectBasePath: String?): String {
    val directory = AiChatSessionTree.normalizePath(workingDirectory)
    if (OSAgnosticPathUtil.isAbsolute(directory)) return directory
    val base = AiChatSessionTree.normalizePath(projectBasePath.orEmpty())
    if (base.isEmpty()) return directory
    if (directory.isEmpty()) return base
    return "$base/$directory"
  }

  /**
   * Opens the file of [path] in the current editor area.
   *
   * A missing file is a no-op. The call returns `true` when the editor opens.
   */
  fun locate(project: Project, workingDirectory: String, path: String): Boolean {
    val absolutePath = resolveFilePath(workingDirectory, path, project.basePath) ?: return false
    val file = LocalFileSystem.getInstance().refreshAndFindFileByPath(absolutePath) ?: return false
    if (!file.isValid) return false
    FileEditorManagerEx.getInstanceEx(project).openFile(
      file,
      FileEditorOpenRequest(
        reuseOpen = true,
        requestFocus = true,
        selectAsCurrent = true,
        openMode = FileEditorOpenMode.DEFAULT,
      ),
    )
    return true
  }
}
