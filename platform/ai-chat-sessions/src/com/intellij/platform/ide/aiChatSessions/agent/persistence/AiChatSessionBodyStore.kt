// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.persistence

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

import com.intellij.diagnostic.rethrowControlFlowException
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.getProjectDataPath
import com.intellij.openapi.util.io.NioFiles
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Stores one session body as a JSON file under the project data directory.
 *
 * The store does not hold the session list. The list lives in [AiChatSessionStore].
 */
internal class AiChatSessionBodyStore(private val directory: Path) {
  constructor(project: Project) : this(project.getProjectDataPath(DIRECTORY_NAME))

  fun load(id: String): List<AiChatMessage> {
    val path = fileOf(id) ?: return emptyList()
    if (!Files.exists(path)) return emptyList()
    return try {
      AiChatSessionCodec.fromJson(Files.readString(path))?.messages ?: emptyList()
    }
    catch (error: Throwable) {
      rethrowControlFlowException(error)
      LOG.warn("Cannot read the AI chat session $id", error)
      emptyList()
    }
  }

  fun save(session: AiChatSession) {
    val path = fileOf(session.id) ?: return
    try {
      Files.createDirectories(directory)
      val temp = path.resolveSibling("${path.fileName}.tmp")
      Files.writeString(temp, AiChatSessionCodec.toJson(session))
      try {
        Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
      }
      catch (_: java.nio.file.AtomicMoveNotSupportedException) {
        Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
      }
    }
    catch (error: Throwable) {
      rethrowControlFlowException(error)
      LOG.warn("Cannot write the AI chat session ${session.id}", error)
    }
  }

  fun delete(id: String) {
    val path = fileOf(id) ?: return
    try {
      Files.deleteIfExists(path)
      Files.deleteIfExists(path.resolveSibling("${path.fileName}.tmp"))
    }
    catch (error: Throwable) {
      rethrowControlFlowException(error)
      LOG.warn("Cannot delete the AI chat session $id", error)
    }
  }

  fun deleteAll() {
    try {
      NioFiles.deleteRecursively(directory)
    }
    catch (error: Throwable) {
      rethrowControlFlowException(error)
      LOG.warn("Cannot delete the AI chat session directory", error)
    }
  }

  private fun fileOf(id: String): Path? {
    if (id.isEmpty() || id.contains('/') || id.contains('\\') || id.contains("..")) {
      LOG.warn("Skipped an invalid AI chat session id")
      return null
    }
    return directory.resolve("$id.json")
  }

  companion object {
    internal const val DIRECTORY_NAME: String = "ai-chat-sessions"

    private val LOG = thisLogger()

    fun directoryOf(project: Project): Path = project.getProjectDataPath(DIRECTORY_NAME)
  }
}
