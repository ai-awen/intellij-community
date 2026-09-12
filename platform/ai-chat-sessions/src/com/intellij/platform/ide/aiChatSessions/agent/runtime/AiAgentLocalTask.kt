// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.runtime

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

import com.antadmin.assistant.runtime.AssistantRuntime
import com.antadmin.assistant.runtime.RunRequest
import com.antadmin.assistant.runtime.StreamSink
import com.antadmin.assistant.transport.StoreUnavailableException
import com.antadmin.assistant.transport.StreamBackend
import com.antadmin.assistant.transport.StreamStore
import com.google.gson.JsonObject
import com.intellij.diagnostic.rethrowControlFlowException
import java.time.Duration
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Owns the producer and the Redis connection of one task. */
internal class AiAgentLocalTask(
  private val request: RunRequest,
  private val backend: StreamBackend,
  runtime: AssistantRuntime,
  private val release: () -> Unit,
) : AutoCloseable {
  private val closed = AtomicBoolean()
  private val failure = AtomicReference<Throwable>()
  val producer: FutureTask<Unit> = FutureTask {
    try {
      runtime.run(request, StreamSink(backend, request.taskId(), request.taskId()))
    }
    catch (error: Throwable) {
      rethrowControlFlowException(error)
      failure.set(error)
    }
  }

  /** Replays the existing envelope protocol. An Error frame does not end the task. */
  fun pullUntilFinish(onEvent: (AiAgentStreamEvent) -> Unit) {
    var cursor = AiAgentAdkProtocol.INITIAL_LAST_ID
    while (!closed.get() && !Thread.currentThread().isInterrupted) {
      val completedBeforeRead = producer.isDone
      val result = readAfter(cursor)
      for (envelope in result.envelopes()) {
        val json = JsonObject().apply {
          addProperty("messageId", envelope.lastId())
          addProperty("payload", envelope.payload())
        }
        for (event in AiAgentAdkProtocol.parseNdjsonLine(json.toString())) {
          onEvent(event)
          if (event.kind == AiAgentStreamEvent.Kind.FINISH) return
        }
      }
      val advanced = cursor != result.nextId()
      cursor = result.nextId()
      if (!advanced && completedBeforeRead) {
        failure.get()?.let { throw it }
        error(AiChatSessionsBundle.message("editor.error.stream.incomplete"))
      }
    }
  }

  private fun readAfter(cursor: String): StreamStore.PullResult {
    var retries = 0
    while (true) {
      try {
        return backend.pull(request.taskId(), cursor, 100, Duration.ofMillis(500))
      }
      catch (error: StoreUnavailableException) {
        if (closed.get() || retries++ >= 3) throw error
        Thread.sleep(250)
      }
    }
  }

  override fun close() {
    if (!closed.compareAndSet(false, true)) return
    producer.cancel(true)
    release()
  }
}
