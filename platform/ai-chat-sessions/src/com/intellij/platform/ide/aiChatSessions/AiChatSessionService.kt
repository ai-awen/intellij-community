// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import org.jetbrains.annotations.Nls
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Holds the AI chat sessions of the project.
 *
 * The store is in memory only. A later change replaces [sessions] with the real session source and keeps the same API,
 * so the tool window and the editor need no change.
 */
@Service(Service.Level.PROJECT)
internal class AiChatSessionService {
  private val listeners = CopyOnWriteArrayList<() -> Unit>()

  @Volatile
  var sessions: List<AiChatSession> = placeholderSessions()
    private set

  fun findById(id: String): AiChatSession? = sessions.find { it.id == id }

  /** Replaces the whole list and tells every listener. */
  fun setSessions(sessions: List<AiChatSession>) {
    this.sessions = sessions.sortedByDescending { it.updatedAtMillis }
    for (listener in listeners) {
      listener()
    }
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

  companion object {
    fun getInstance(project: Project): AiChatSessionService = project.service()

    // TODO replace with the real session source
    @Suppress("HardCodedStringLiteral")
    private fun placeholderSessions(): List<AiChatSession> = listOf(
      AiChatSession(
        id = "sample-1",
        title = "New chat",
        updatedAtMillis = 0,
        workingDirectory = "temp",
        messages = listOf(
          AiChatMessage.Text(AiChatAuthor.USER, "Add an end-to-end test for the tools directory."),
          AiChatMessage.FileChange(
            kind = AiChatFileChangeKind.CREATED,
            path = "tools/e2e-test.html",
            addedLines = 15,
            removedLines = 0,
            detail = "<!doctype html>\n<title>e2e</title>\n<canvas></canvas>",
          ),
          AiChatMessage.FileChange(
            kind = AiChatFileChangeKind.EDITED,
            path = "tools/run-e2e.mjs",
            addedLines = 133,
            removedLines = 2,
            detail = "@@ -1,2 +1,4 @@\n-console.log('old')\n+import { run } from './e2e.mjs'\n+await run()",
          ),
          AiChatMessage.Command(
            commandLine = "node tools/run-e2e.mjs",
            output = "ok: 5 cards\nwait canvas\nscreenshot: black",
            status = AiChatToolStatus.COMPLETED,
          ),
          AiChatMessage.Tool(
            name = "web_search",
            status = AiChatToolStatus.COMPLETED,
            detail = "query: canvas screenshot black\n1. Check requestAnimationFrame in headless mode.",
          ),
          AiChatMessage.Text(
            AiChatAuthor.ASSISTANT,
            """
            The test opens the page, waits for the canvas, and takes a screenshot.

            - The run shows the title and the five cards
            - The screenshot is still **black**

            ```js
            function draw() {
              requestAnimationFrame(draw)
            }
            ```

            Next step: check the frame loop at https://developer.mozilla.org/en-US/docs/Web/API/Window/requestAnimationFrame
            """.trimIndent(),
          ),
        ),
      ),
      AiChatSession(id = "sample-2", title = "hello", updatedAtMillis = 0, workingDirectory = "temp"),
      AiChatSession(
        id = "sample-3",
        title = "Continue the shooter game",
        updatedAtMillis = 0,
        workingDirectory = "temp",
      ),
    )
  }
}
