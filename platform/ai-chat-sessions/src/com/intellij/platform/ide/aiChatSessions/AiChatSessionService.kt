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

  /** Adds an empty session and returns it. The list keeps the newest session first. */
  fun addSession(title: @Nls String): AiChatSession {
    val session = AiChatSession(id = UUID.randomUUID().toString(), title = title, updatedAtMillis = System.currentTimeMillis())
    setSessions(sessions + session)
    return session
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
            "The test opens the page, waits for the canvas, and takes a screenshot. " +
            "The run shows the title and the five cards. The screenshot is still black, so the next step checks the frame loop.",
          ),
        ),
      ),
      AiChatSession(id = "sample-2", title = "hello", updatedAtMillis = 0),
    )
  }
}
