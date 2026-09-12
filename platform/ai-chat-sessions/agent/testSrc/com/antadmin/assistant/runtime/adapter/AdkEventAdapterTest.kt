// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.antadmin.assistant.runtime.adapter

import com.google.adk.events.Event
import com.google.genai.types.Content
import com.google.genai.types.FunctionCall
import com.google.genai.types.FunctionResponse
import com.google.genai.types.Part
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

internal class AdkEventAdapterTest {
  @Test
  fun `closes thinking before the first text delta`() {
    val adapter = AdkEventAdapter("turn", "provider", "model")
    val thought = adapter.frames(event(true, thinking("Plan"))).single().content()
    val frames = adapter.frames(event(true, Part.fromText("Answer"))).map { it.content() }
    assertEquals(listOf("thinking", "markdown"), frames.map { it.type() })
    assertEquals(thought.id(), frames[0].id())
    assertEquals("finish", frames[0].status())
    assertEquals("", frames[0].data())
    assertEquals("running", frames[1].status())
    assertEquals("Answer", frames[1].data())
  }

  @Test
  fun `places thinking first within a complete response`() {
    val adapter = AdkEventAdapter("turn", "provider", "model")
    val frames = adapter.frames(event(false, Part.fromText("Answer"), thinking("Plan"))).map { it.content() }
    assertEquals(listOf("thinking", "markdown"), frames.map { it.type() })
    assertEquals(listOf("Plan", "Answer"), frames.map { it.data() })
    assertEquals(listOf("finish", "finish"), frames.map { it.status() })
  }

  @Test
  fun `closes open content before tools and gives the next response new IDs`() {
    val adapter = AdkEventAdapter("turn", "provider", "model")
    val thoughtId = adapter.frames(event(true, thinking("Plan"))).single().content().id()
    val textId = adapter.frames(event(true, Part.fromText("Before"))).last().content().id()
    val call = Part.builder().functionCall(FunctionCall.builder().id("call-1").name("files").build()).build()
    val frames = adapter.frames(event(false, call)).map { it.content() }
    assertEquals(listOf("markdown", "tool_call"), frames.map { it.type() })
    assertEquals(textId, frames[0].id())
    assertEquals("finish", frames[0].status())

    val response = Part.builder().functionResponse(
      FunctionResponse.builder().id("call-1").name("files").response(mapOf<String, Any>("result" to "Read")).build(),
    ).build()
    adapter.frames(Event.builder().author("assistant").content(Content.builder().role("user").parts(response).build()).build())
    val nextThoughtId = adapter.frames(event(true, thinking("Review"))).single().content().id()
    val nextTextId = adapter.frames(event(true, Part.fromText("After"))).last().content().id()
    assertNotEquals(thoughtId, nextThoughtId)
    assertNotEquals(textId, nextTextId)
    val complete = adapter.frames(event(false, thinking("Review complete"), Part.fromText("After the tool"))).map { it.content() }
    assertEquals(listOf(nextThoughtId, nextTextId), complete.map { it.id() })
  }

  @Test
  fun `closes thinking when the response contains only a tool call`() {
    val adapter = AdkEventAdapter("turn", "provider", "model")
    adapter.frames(event(true, thinking("Plan")))
    val call = Part.builder().functionCall(FunctionCall.builder().id("call-1").name("files").build()).build()
    val frames = adapter.frames(event(false, call)).map { it.content() }
    assertEquals(listOf("thinking", "tool_call"), frames.map { it.type() })
    assertEquals("finish", frames[0].status())
  }

  @Test
  fun `an empty final event closes content and starts a new response`() {
    val adapter = AdkEventAdapter("turn", "provider", "model")
    val first = adapter.frames(event(true, Part.fromText("Before"))).single().content()
    val finish = adapter.frames(event(false)).single().content()
    assertEquals(first.id(), finish.id())
    assertEquals("finish", finish.status())
    val next = adapter.frames(event(true, Part.fromText("After"))).single().content()
    assertNotEquals(first.id(), next.id())
  }

  private fun event(partial: Boolean, vararg parts: Part): Event {
    return Event.builder().author("assistant").partial(partial)
      .content(Content.builder().role("model").parts(parts.toList()).build()).build()
  }

  private fun thinking(text: String): Part = Part.builder().thought(true).text(text).build()
}
