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

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManagerKeys
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.UserDataHolder
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.annotations.NonNls
import java.beans.PropertyChangeListener
import javax.swing.JComponent

/** Opens an [AiAgentSettingsFile] in an editor tab. */
internal class AiAgentSettingsEditorProvider : FileEditorProvider, DumbAware {
  override fun accept(project: Project, file: VirtualFile): Boolean = file is AiAgentSettingsFile

  override fun acceptRequiresReadAction(): Boolean = false

  override fun createEditor(project: Project, file: VirtualFile): FileEditor = AiAgentSettingsEditor(project, file as AiAgentSettingsFile)

  override fun getEditorTypeId(): @NonNls String = "AiAgentSettingsEditor"

  override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR

  override fun isDumbAware(): Boolean = true
}

/** The editor tab of the agent settings. The tab shows the settings in an [AiAgentSettingsPanel]. */
internal class AiAgentSettingsEditor(
  project: Project,
  private val file: AiAgentSettingsFile,
) : FileEditor {
  private val userDataHolder: UserDataHolder = UserDataHolderBase()
  private val panel = AiAgentSettingsPanel(project)

  init {
    userDataHolder.putUserData(FileEditorManagerKeys.DUMB_AWARE, true)
    panel.component.registerValidators(this)
    panel.reset()
  }

  override fun getFile(): VirtualFile = file

  override fun getComponent(): JComponent = panel.component

  override fun getPreferredFocusedComponent(): JComponent = panel.preferredFocusedComponent

  override fun getName(): String = AiChatSessionsBundle.message("settings.title")

  override fun setState(state: FileEditorState) = Unit

  override fun isModified(): Boolean = panel.isModified()

  override fun isValid(): Boolean = true

  override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit

  override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

  override fun dispose() = Unit

  override fun <T> getUserData(key: Key<T?>): T? = userDataHolder.getUserData(key)

  override fun <T> putUserData(key: Key<T?>, value: T?) {
    userDataHolder.putUserData(key, value)
  }
}
