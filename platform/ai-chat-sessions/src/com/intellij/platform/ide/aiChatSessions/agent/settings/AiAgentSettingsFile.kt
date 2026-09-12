// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.settings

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
import com.intellij.openapi.fileTypes.FileType
import com.intellij.testFramework.LightVirtualFile
import javax.swing.Icon

/**
 * The file type of the agent settings tab. The type is binary and read only, so no text editor tries to open the file.
 */
internal class AiAgentSettingsFileType private constructor() : FileType {
  override fun getName(): String = "AiAgentSettings"

  override fun getDescription(): String = AiChatSessionsBundle.message("filetype.ai.agent.settings.description")

  override fun getDefaultExtension(): String = ""

  override fun getIcon(): Icon = AllIcons.General.Settings

  override fun isBinary(): Boolean = true

  override fun isReadOnly(): Boolean = true

  companion object {
    val INSTANCE: AiAgentSettingsFileType = AiAgentSettingsFileType()
  }
}

/**
 * The editor tab of the agent settings.
 *
 * [equals] and [hashCode] treat every instance as the same file, so a second open focuses the open tab.
 */
internal class AiAgentSettingsFile : LightVirtualFile(
  AiChatSessionsBundle.message("settings.title"),
  AiAgentSettingsFileType.INSTANCE,
  "",
) {
  init {
    isWritable = false
  }

  override fun equals(other: Any?): Boolean = other is AiAgentSettingsFile

  override fun hashCode(): Int = 0
}
