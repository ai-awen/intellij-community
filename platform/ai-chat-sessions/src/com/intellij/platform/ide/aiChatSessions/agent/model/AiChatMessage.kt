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

/** The author of a text message. */
internal enum class AiChatAuthor {
  USER,
  ASSISTANT,
}

/** The kind of change that the assistant made to a file. */
internal enum class AiChatFileChangeKind {
  CREATED,
  EDITED,
  DELETED,
  READ,
}

/** The state of a file-tool approval on a card. */
internal enum class AiChatApprovalStatus {
  NONE,
  PENDING,
  APPROVED,
  REJECTED,
}

/** The state of a tool call in the message stream. */
internal enum class AiChatToolStatus {
  RUNNING,
  COMPLETED,
  FAILED,
}

/**
 * One item of the message stream of a session. The stream shows the items in the order of the list.
 */
internal sealed interface AiChatMessage {
  /**
   * A text message.
   *
   * @param author the side that wrote the text.
   * @param text the text the stream shows.
   */
  data class Text(val author: AiChatAuthor, val text: @Nls String) : AiChatMessage

  /**
   * A thought from the assistant. The stream shows it in a separate card.
   *
   * @param itemId the protocol id of the thought. The stream merges frames with this id.
   * @param text the thought the card shows.
   * @param streaming true while the protocol still streams this thought.
   */
  data class Thinking(
    val itemId: String,
    val text: String,
    val streaming: Boolean,
  ) : AiChatMessage

  /**
   * A file that the assistant created, edited, deleted, or read.
   *
   * @param kind tells if the assistant created the file, edited it, deleted it, or read it.
   * @param path the path the stream shows. The path is relative to the working directory of the session.
   * @param addedLines the count of the added lines.
   * @param removedLines the count of the removed lines.
   * @param detail extra text the card shows after the user expands the row. An empty value keeps the row closed.
   * @param toolCallId the protocol id of the files tool call.
   * @param approvalId the confirmation id of a pending approval.
   * @param approvalStatus the user decision on the file action.
   * @param status the state of the tool call.
   */
  data class FileChange(
    val kind: AiChatFileChangeKind,
    val path: String,
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val detail: String = "",
    val toolCallId: String = "",
    val approvalId: String = "",
    val approvalStatus: AiChatApprovalStatus = AiChatApprovalStatus.NONE,
    val status: AiChatToolStatus = AiChatToolStatus.COMPLETED,
  ) : AiChatMessage

  /**
   * A command that the assistant ran.
   *
   * @param commandLine the command line the stream shows.
   * @param output the text the card shows after the user expands the row. An empty value keeps the row closed.
   * @param status the state of the run.
   * @param toolCallId the protocol id of the terminal tool call.
   * @param approvalId the confirmation id of a pending approval.
   * @param approvalStatus the user decision on the command.
   */
  data class Command(
    val commandLine: String,
    val output: String = "",
    val status: AiChatToolStatus = AiChatToolStatus.COMPLETED,
    val toolCallId: String = "",
    val approvalId: String = "",
    val approvalStatus: AiChatApprovalStatus = AiChatApprovalStatus.NONE,
  ) : AiChatMessage

  /**
   * A tool call that has no specialized card. The stream uses this for an MCP tool and for any other unknown tool.
   *
   * @param name the tool name the header shows.
   * @param status the state of the call.
   * @param detail extra text the card shows after the user expands the row. An empty value keeps the row closed.
   */
  data class Tool(
    val name: String,
    val status: AiChatToolStatus = AiChatToolStatus.COMPLETED,
    val detail: String = "",
  ) : AiChatMessage
}
