// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.service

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

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import org.jetbrains.annotations.Nls
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Future

/**
 * Holds the AI chat sessions of the project.
 *
 * The list lives in [AiChatSessionStore]. Each session body lives in [AiChatSessionBodyStore].
 */
@Service(Service.Level.PROJECT)
internal class AiChatSessionService(private val project: Project) {
  private val metadata: AiChatSessionStore = AiChatSessionStore.getInstance(project)
  private val bodies: AiChatSessionBodyStore = AiChatSessionBodyStore(project)
  private val listeners = CopyOnWriteArrayList<() -> Unit>()
  private val streamingSessions = ConcurrentHashMap<String, Future<*>>()

  @Volatile
  var sessions: List<AiChatSession> = loadSessions()
    private set

  fun findById(id: String): AiChatSession? = sessions.find { it.id == id }

  fun isStreaming(id: String): Boolean = streamingSessions.containsKey(id)

  fun startStreaming(id: String, request: Future<*>) {
    streamingSessions[id] = request
    notifyListeners()
  }

  fun finishStreaming(id: String) {
    streamingSessions.remove(id)
    notifyListeners()
  }

  fun stopStreaming(id: String) {
    streamingSessions.remove(id)?.cancel(true)
    notifyListeners()
  }

  fun activeSession(): AiChatSession? = metadata.activeSessionId()?.let(::findById)

  fun setActiveSession(id: String?) {
    val normalizedId = id?.takeIf { findById(it) != null }
    metadata.setActiveSessionId(normalizedId)
    notifyListeners()
  }

  /** Replaces the whole list, writes the store, and tells every listener. */
  fun setSessions(sessions: List<AiChatSession>) {
    val previousIds = this.sessions.map { it.id }.toSet()
    val next = sessions.sortedByDescending { it.updatedAtMillis }
    this.sessions = next
    persist(previousIds, next)
    notifyListeners()
  }

  /**
   * Adds an empty session and returns it. The list keeps the newest session first.
   *
   * The new session copies the default permission and the default model.
   */
  fun addSession(title: @Nls String, workingDirectory: String = ""): AiChatSession {
    val settings = AiAgentSettings.getInstance()
    val session = AiChatSession(
      id = UUID.randomUUID().toString(),
      title = title,
      updatedAtMillis = System.currentTimeMillis(),
      workingDirectory = workingDirectory,
      permission = settings.defaultPermission,
      modelId = settings.defaultModelId,
    )
    setSessions(sessions + session)
    return session
  }

  /**
   * Replaces the messages of the session with [id] and writes the session body.
   *
   * A missing session is a no-op. The call does not write during a stream token.
   */
  fun replaceMessages(id: String, messages: List<AiChatMessage>) {
    val existing = findById(id) ?: return
    if (existing.messages == messages) return
    setSessions(sessions.map { session ->
      if (session.id == id) {
        session.copy(messages = messages.toList(), updatedAtMillis = System.currentTimeMillis())
      }
      else {
        session
      }
    })
  }

  /**
   * Drops the session with [id] from the list and closes the matching editor tab.
   *
   * A missing session is a no-op. Closing the editor tab does not delete the session.
   */
  fun removeSession(id: String) {
    if (findById(id) == null) return
    stopStreaming(id)
    setSessions(sessions.filter { it.id != id })
    val file = AiChatSessionFile(id, "")
    val application = ApplicationManager.getApplication()
    if (application.isDispatchThread) {
      FileEditorManager.getInstance(project).closeFile(file)
    }
    else {
      application.invokeLater { FileEditorManager.getInstance(project).closeFile(file) }
    }
  }

  /**
   * Stores [permission] and [modelId] on the session, then copies them to the defaults.
   *
   * A later [addSession] call copies those defaults. A missing session still updates the defaults.
   */
  fun updateSessionConfig(id: String, permission: AiChatPermission, modelId: String) {
    val normalizedModelId = modelId.trim()
    rememberDefaults(permission, normalizedModelId)
    val existing = findById(id) ?: return
    if (existing.permission == permission && existing.modelId == normalizedModelId) {
      return
    }
    setSessions(sessions.map { session ->
      if (session.id == id) session.copy(permission = permission, modelId = normalizedModelId) else session
    })
  }

  /** Copies [permission] and [modelId] to the defaults that a new session uses. */
  internal fun rememberDefaults(permission: AiChatPermission, modelId: String) {
    val settings = AiAgentSettings.getInstance()
    settings.defaultPermission = permission
    settings.defaultModelId = modelId
  }

  /** Calls [listener] after every [setSessions] call. The caller removes it with [removeListener]. */
  fun addListener(listener: () -> Unit) {
    listeners.add(listener)
  }

  fun removeListener(listener: () -> Unit) {
    listeners.remove(listener)
  }

  private fun persist(previousIds: Set<String>, next: List<AiChatSession>) {
    metadata.replaceAll(next)
    val nextIds = next.map { it.id }.toSet()
    for (session in next) {
      bodies.save(session)
    }
    for (id in previousIds - nextIds) {
      bodies.delete(id)
    }
  }

  private fun notifyListeners() {
    for (listener in listeners) {
      listener()
    }
  }

  private fun loadSessions(): List<AiChatSession> {
    val loaded = metadata.records().mapNotNull { record ->
      val id = record.id.orEmpty()
      if (id.isEmpty()) return@mapNotNull null
      AiChatSession(
        id = id,
        title = record.title.orEmpty(),
        updatedAtMillis = record.updatedAtMillis,
        workingDirectory = record.workingDirectory.orEmpty(),
        messages = bodies.load(id),
        permission = record.permission,
        modelId = record.modelId.orEmpty(),
      )
    }
    return loaded.sortedByDescending { it.updatedAtMillis }
  }

  companion object {
    fun getInstance(project: Project): AiChatSessionService = project.service()
  }
}
