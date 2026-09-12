// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.ui.editor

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
import com.intellij.openapi.fileEditor.FileEditorManagerKeys
import com.intellij.openapi.fileTypes.FileType
import com.intellij.testFramework.LightVirtualFile
import javax.swing.Icon

/**
 * The file type of an AI chat session tab. The type is binary and read only, so no text editor tries to open the file.
 */
internal class AiChatSessionFileType private constructor() : FileType {
  override fun getName(): String = "AiChatSession"

  override fun getDescription(): String = AiChatSessionsBundle.message("filetype.ai.chat.session.description")

  override fun getDefaultExtension(): String = ""

  override fun getIcon(): Icon = AllIcons.Toolwindows.ToolWindowAskAI

  override fun isBinary(): Boolean = true

  override fun isReadOnly(): Boolean = true

  companion object {
    val INSTANCE: AiChatSessionFileType = AiChatSessionFileType()
  }
}

/**
 * The editor tab of one session.
 *
 * [equals] and [hashCode] use [sessionId] alone, so a second open of the same session focuses the open tab
 * instead of adding a tab.
 */
internal class AiChatSessionFile(val sessionId: String, title: String) :
  LightVirtualFile(title, AiChatSessionFileType.INSTANCE, "") {

  init {
    isWritable = false
    putUserData(FileEditorManagerKeys.FORBID_TAB_SPLIT, true)
    putUserData(FileEditorManagerKeys.FORBID_PREVIEW_TAB, true)
  }

  override fun equals(other: Any?): Boolean = other is AiChatSessionFile && other.sessionId == sessionId

  override fun hashCode(): Int = sessionId.hashCode()
}
