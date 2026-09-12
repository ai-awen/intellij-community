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

import com.antadmin.assistant.runtime.Message
import com.antadmin.assistant.runtime.RunRequest
import com.antadmin.assistant.runtime.adk.AdkAssistantRuntime
import com.antadmin.assistant.runtime.adk.OpenAiCompatibleModelResolver
import com.antadmin.assistant.runtime.adk.WorkspacePromptProvider
import com.antadmin.assistant.runtime.approval.ConfirmationRegistry
import com.antadmin.assistant.runtime.spi.Authorization
import com.antadmin.assistant.runtime.tools.WorkspaceToolProvider
import com.antadmin.assistant.transport.redis.RedisStreamBackend
import com.intellij.diagnostic.rethrowControlFlowException
import com.intellij.util.concurrency.AppExecutorUtil
import io.lettuce.core.RedisClient
import io.lettuce.core.RedisURI
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Runs ADK in the editor process. Redis retains the existing event protocol. */
internal class AiAgentAdkClient : AutoCloseable {
  private val tasks = ConcurrentHashMap<String, AiAgentLocalTask>()
  private val confirmations = ConfirmationRegistry()
  private val closed = AtomicBoolean()

  fun createTask(
    conversationId: String,
    model: String,
    apiKey: String,
    modelBaseUrl: String,
    messages: List<Pair<String, String>>,
    workingDirectory: String = "",
    toolAccessMode: String = "",
  ): String {
    check(!closed.get())
    val taskId = "assistant-task-" + UUID.randomUUID()
    val request = RunRequest.builder()
      .taskId(taskId)
      .conversationId(conversationId)
      .userUid("anonymous")
      .model(model)
      .apiKey(apiKey)
      .baseUrl(modelBaseUrl)
      .workingDirectory(workingDirectory)
      .toolAccessMode(toolAccessMode)
      .messages(messages.map { (role, text) -> Message("", role, text, emptyList(), emptyList(), "", "", emptyMap()) })
      .build()
    val redis = RedisClient.create(redisUri())
    val backend = try {
      RedisStreamBackend(redis)
    }
    catch (error: Throwable) {
      try {
        rethrowControlFlowException(error)
        throw IllegalStateException(AiChatSessionsBundle.message("editor.error.redis.unavailable"), error)
      }
      finally {
        redis.shutdown()
      }
    }
    val runtime = AdkAssistantRuntime(
      OpenAiCompatibleModelResolver(), WorkspaceToolProvider(confirmations), WorkspacePromptProvider(), Authorization.permitAll(),
    )
    val task = AiAgentLocalTask(request, backend, runtime) {
      confirmations.clear(taskId)
      try {
        backend.close()
      }
      finally {
        redis.shutdown()
      }
    }
    tasks[taskId] = task
    try {
      check(!closed.get())
      AppExecutorUtil.getAppExecutorService().execute(task.producer)
    }
    catch (error: Throwable) {
      try {
        rethrowControlFlowException(error)
        throw error
      }
      finally {
        releaseTask(taskId)
      }
    }
    return taskId
  }

  /** Delivers a decision to the task that owns the pending tool. */
  fun confirmTool(taskId: String, confirmationId: String, confirmed: Boolean) {
    check(tasks.containsKey(taskId) && confirmations.submit(taskId, confirmationId, confirmed)) {
      AiChatSessionsBundle.message("editor.error.confirmation.expired")
    }
  }

  fun pullUntilFinish(taskId: String, onEvent: (AiAgentStreamEvent) -> Unit) {
    val task = checkNotNull(tasks[taskId])
    try {
      task.pullUntilFinish(onEvent)
    }
    finally {
      releaseTask(taskId)
    }
  }

  fun cancelTask(taskId: String) {
    releaseTask(taskId)
  }

  private fun releaseTask(taskId: String) {
    tasks.remove(taskId)?.close()
  }

  /** Cancels all owned tasks. Call outside the EDT because Redis shutdown can block. */
  override fun close() {
    closed.set(true)
    for (taskId in tasks.keys) releaseTask(taskId)
  }

  private fun redisUri(): RedisURI {
    val environment = System.getenv("ASSISTANT_REDIS_URI")?.takeIf { it.isNotBlank() }
    val settings = AiAgentSettings.getInstance()
    val uri = RedisURI.create(environment ?: settings.redisUrl)
    if (environment == null) {
      if (settings.redisUsername.isNotEmpty()) uri.username = settings.redisUsername
      val password = settings.redisPassword
      if (password.isNotEmpty()) uri.setPassword(password.toCharArray())
    }
    uri.timeout = Duration.ofSeconds(5)
    return uri
  }
}

internal fun selectedModelId(selectedItem: String?, settings: AiAgentSettings, defaultLabel: String): String {
  val selected = selectedItem.orEmpty().trim()
  if (selected.isNotEmpty() && selected != defaultLabel) {
    return selected
  }
  return settings.models.firstOrNull().orEmpty()
}

internal fun roleOf(author: AiChatAuthor): String = when (author) {
  AiChatAuthor.USER -> "user"
  AiChatAuthor.ASSISTANT -> "assistant"
}

internal fun historyMessages(messages: List<AiChatMessage>): List<Pair<String, String>> {
  val history = ArrayList<Pair<String, String>>()
  for (message in messages) {
    if (message is AiChatMessage.Text && message.text.isNotEmpty()) {
      history.add(roleOf(message.author) to message.text)
    }
  }
  return history
}
