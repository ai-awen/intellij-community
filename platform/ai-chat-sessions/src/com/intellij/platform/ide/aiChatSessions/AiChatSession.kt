// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import org.jetbrains.annotations.Nls

/**
 * One AI chat session in the session list.
 *
 * @param id identifies the session for the whole lifetime of the project. The editor tab uses it to find the session again.
 * @param title the text the list and the editor tab show.
 * @param updatedAtMillis the epoch time of the last message. The list sorts on it.
 * @param workingDirectory the directory the header of the editor tab shows. An empty value hides the directory.
 * @param messages the message stream of the session, in the order the editor tab shows.
 */
internal data class AiChatSession(
  val id: String,
  val title: @Nls String,
  val updatedAtMillis: Long,
  val workingDirectory: String = "",
  val messages: List<AiChatMessage> = emptyList(),
)
