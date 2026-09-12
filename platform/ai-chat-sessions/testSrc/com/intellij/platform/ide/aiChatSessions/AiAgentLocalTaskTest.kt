// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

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

import com.antadmin.assistant.protocol.Frames
import com.antadmin.assistant.runtime.AssistantRuntime
import com.antadmin.assistant.runtime.RunRequest
import com.antadmin.assistant.runtime.StreamSink
import com.antadmin.assistant.transport.MemoryStreamBackend
import com.antadmin.assistant.transport.StreamBackend
import com.antadmin.assistant.transport.StreamStore
import com.antadmin.assistant.transport.StoreUnavailableException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@Timeout(10)
internal class AiAgentLocalTaskTest {
  @Test
  fun `reads every frame through Finish after an Error`() {
    val backend = MemoryStreamBackend()
    val runtime = AssistantRuntime { _, sink ->
      sink.accept(Frames.markdown("text", "running", "before"))
      sink.accept(Frames.error("1701", "model error", ""))
      sink.accept(Frames.markdown("text", "finish", "after"))
      sink.accept(Frames.finish())
    }
    val task = AiAgentLocalTask(RunRequest.builder().taskId("task").build(), backend, runtime) {}
    task.use {
      it.producer.run()
      val events = ArrayList<AiAgentStreamEvent>()
      it.pullUntilFinish(events::add)
      assertEquals(listOf("before", "model error", "after", ""), events.map { event -> event.text })
      assertEquals(AiAgentStreamEvent.Kind.FINISH, events.last().kind)
      assertEquals(4, events.map { event -> event.lastId }.distinct().size)
      assertEquals(4, backend.pull("task", "0-0", 100, Duration.ZERO).envelopes().size)
    }
  }

  @Test
  fun `advances the shared cursor past records of another task`() {
    val backend = MemoryStreamBackend()
    val other = StreamSink(backend, "other", "other")
    repeat(120) { other.accept(Frames.markdown("other", "running", "hidden")) }
    val task = AiAgentLocalTask(
      RunRequest.builder().taskId("task").build(), backend,
      AssistantRuntime { _, sink -> sink.accept(Frames.finish()) },
    ) {}
    task.use {
      it.producer.run()
      val events = ArrayList<AiAgentStreamEvent>()
      it.pullUntilFinish(events::add)
      assertEquals(listOf(AiAgentStreamEvent.Kind.FINISH), events.map { event -> event.kind })
    }
  }

  @Test
  fun `retries a failed read from the last delivered cursor`() {
    val memory = MemoryStreamBackend()
    val cursors = ArrayList<String>()
    val backend = object : StreamBackend by memory {
      override fun pull(taskId: String, lastId: String, count: Int, block: Duration): StreamStore.PullResult {
        cursors.add(lastId)
        if (cursors.size == 2) throw StoreUnavailableException()
        return memory.pull(taskId, lastId, 1, block)
      }
    }
    AiAgentLocalTask(
      RunRequest.builder().taskId("task").build(), backend,
      AssistantRuntime { _, sink ->
        sink.accept(Frames.markdown("text", "running", "once"))
        sink.accept(Frames.finish())
      },
    ) {}.use {
      it.producer.run()
      val events = ArrayList<AiAgentStreamEvent>()
      it.pullUntilFinish(events::add)
      assertEquals(listOf("0-0", "1-0", "1-0"), cursors)
      assertEquals(listOf("once", ""), events.map { event -> event.text })
    }
  }

  @Test
  fun `reports a producer failure without waiting forever`() {
    val failure = IllegalStateException("producer failed")
    AiAgentLocalTask(
      RunRequest.builder().taskId("task").build(), MemoryStreamBackend(),
      AssistantRuntime { _, _ -> throw failure },
    ) {}.use {
      it.producer.run()
      assertEquals(failure, assertThrows(IllegalStateException::class.java) { it.pullUntilFinish {} })
    }
  }

  @Test
  fun `closing interrupts the producer and releases resources once`() {
    val started = CountDownLatch(1)
    val stopped = CountDownLatch(1)
    val releases = AtomicInteger()
    val task = AiAgentLocalTask(
      RunRequest.builder().taskId("task").build(), MemoryStreamBackend(),
      AssistantRuntime { _, _ ->
        started.countDown()
        try {
          CountDownLatch(1).await()
        }
        finally {
          stopped.countDown()
        }
      },
    ) { releases.incrementAndGet() }
    val executor = Executors.newSingleThreadExecutor()
    try {
      executor.execute(task.producer)
      assertTrue(started.await(5, TimeUnit.SECONDS))
      task.close()
      task.close()
      assertTrue(stopped.await(5, TimeUnit.SECONDS))
      assertTrue(task.producer.isCancelled)
      assertEquals(1, releases.get())
      var called = false
      task.pullUntilFinish { called = true }
      assertFalse(called)
    }
    finally {
      task.close()
      executor.shutdownNow()
    }
  }
}
