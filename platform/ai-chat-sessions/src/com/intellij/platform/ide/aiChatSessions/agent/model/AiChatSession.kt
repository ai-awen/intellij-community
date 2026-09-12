// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.model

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

import org.jetbrains.annotations.Nls

/** The level of access that the session gives to the assistant. */
internal enum class AiChatPermission {
  /** The assistant asks before every action that changes the project. */
  DEFAULT,

  /** The assistant runs every action without a question. */
  FULL_ACCESS,
}

/**
 * One AI chat session in the session list.
 *
 * @param id identifies the session for the whole lifetime of the project. The editor tab uses it to find the session again.
 * @param title the text the list and the editor tab show.
 * @param updatedAtMillis the epoch time of the last message. The list sorts on it.
 * @param workingDirectory the directory of the session. The tree groups sessions by this value.
 * An empty value hides the directory.
 * @param messages the message stream of the session, in the order the editor tab shows.
 * @param permission the access the session gives to the assistant.
 * @param modelId the model the session uses. An empty value uses the first model.
 */
internal data class AiChatSession(
  val id: String,
  val title: @Nls String,
  val updatedAtMillis: Long,
  val workingDirectory: String = "",
  val messages: List<AiChatMessage> = emptyList(),
  val permission: AiChatPermission = AiChatPermission.DEFAULT,
  val modelId: String = "",
)
