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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class AiStreamScrollTest {
  @Test
  fun `locks history position when the user scrolls upward`() {
    val controller = controller()
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    controller.handleScroll(geometry(scrollTop = 500))

    assertTrue(controller.userScrollLocked)
    assertFalse(controller.isAtBottom)
    assertFalse(controller.shouldFollowLatest(geometry(scrollTop = 500, contentHeight = 1400)))
  }

  @Test
  fun `does not resume bottom following when content collapses after a history scroll`() {
    val controller = controller(threshold = 24.0)
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    controller.lockUserHistoryScroll(start)

    val collapsed = geometry(scrollTop = 600, contentHeight = 1000)
    controller.handleScroll(collapsed)
    assertFalse(controller.syncContent(collapsed))

    val grown = geometry(scrollTop = 600, contentHeight = 1200)
    assertFalse(controller.syncContent(grown))
    assertTrue(controller.userScrollLocked)
    assertFalse(controller.isAtBottom)

    controller.requestScrollToBottom()
    val afterJump = geometry(scrollTop = 800)
    assertTrue(controller.shouldFollowLatest(afterJump))
    assertFalse(controller.userScrollLocked)
    assertTrue(controller.isAtBottom)
  }

  @Test
  fun `unlocks bottom following after the user scrolls back to the bottom`() {
    val controller = controller(threshold = 24.0)
    val start = geometry(scrollTop = 500)
    controller.attach(start)
    controller.handleScroll(start)
    controller.lockUserHistoryScroll(start)
    controller.handleScroll(geometry(scrollTop = 776))

    assertFalse(controller.userScrollLocked)
    assertTrue(controller.isAtBottom)
  }

  @Test
  fun `treats 98 percent scroll progress as the bottom for the jump button`() {
    val controller = AiStreamScrollController()
    val nearBottom = geometry(scrollTop = 980, contentHeight = 1400)
    controller.attach(nearBottom)
    controller.handleScroll(nearBottom)
    assertTrue(controller.isAtBottom)

    controller.handleScroll(geometry(scrollTop = 970, contentHeight = 1400))
    assertFalse(controller.isAtBottom)
  }

  @Test
  fun `hides the jump button when a locked scroller settles at 98 percent`() {
    val controller = AiStreamScrollController()
    val start = geometry(scrollTop = 500, contentHeight = 1400)
    controller.attach(start)
    controller.handleScroll(start)
    controller.lockUserHistoryScroll(start)
    assertFalse(controller.isAtBottom)

    controller.handleScroll(geometry(scrollTop = 980, contentHeight = 1400))
    assertTrue(controller.userScrollLocked)
    assertTrue(controller.isAtBottom)
  }

  @Test
  fun `keeps following when content grows after an explicit scroll to bottom`() {
    val controller = controller(threshold = 24.0)
    val start = geometry(scrollTop = 500)
    controller.attach(start)
    controller.lockUserHistoryScroll(start)
    controller.requestScrollToBottom()

    assertFalse(controller.userScrollLocked)
    assertTrue(controller.isAtBottom)

    val grown = geometry(scrollTop = 800, contentHeight = 1400)
    assertTrue(controller.syncContent(grown))
  }

  @Test
  fun `keeps streamed history stable until the user returns to the bottom`() {
    val controller = controller(threshold = 24.0)
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    controller.handleScroll(geometry(scrollTop = 500))

    val grownWhileLocked = geometry(scrollTop = 500, contentHeight = 1400)
    assertFalse(controller.syncContent(grownWhileLocked))
    assertTrue(controller.userScrollLocked)

    controller.handleScroll(geometry(scrollTop = 1000, contentHeight = 1400))
    val grownWhileFollowing = geometry(scrollTop = 1000, contentHeight = 1500)
    assertTrue(controller.syncContent(grownWhileFollowing))
    assertFalse(controller.userScrollLocked)
    assertTrue(controller.isAtBottom)
  }

  @Test
  fun `does not lock when layout clamps scroll after content collapse`() {
    val controller = controller()
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    controller.handleScroll(geometry(scrollTop = 600, contentHeight = 1000))

    assertFalse(controller.userScrollLocked)
    assertTrue(controller.shouldFollowLatest(geometry(scrollTop = 600, contentHeight = 1000)))
  }

  @Test
  fun `pauses bottom following until the caller resumes it`() {
    val controller = controller(threshold = 24.0)
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    controller.pauseAutoFollow()

    assertFalse(controller.syncContent(geometry(scrollTop = 800, contentHeight = 1300)))
    assertTrue(controller.autoFollowPaused)

    controller.lockUserHistoryScroll(geometry(scrollTop = 720, contentHeight = 1300))
    controller.resumeAutoFollow()
    assertFalse(controller.autoFollowPaused)
    assertTrue(controller.userScrollLocked)
    assertFalse(controller.syncContent(geometry(scrollTop = 720, contentHeight = 1300)))
  }

  @Test
  fun `does not follow when auto scroll is off`() {
    val controller = AiStreamScrollController(autoScroll = { false })
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    assertFalse(controller.shouldFollowLatest(start))
  }

  @Test
  fun `requires overflow before a nested scroller follows`() {
    val controller = AiStreamScrollController(requireVerticalOverflow = { true }, threshold = 24.0)
    val shortContent = geometry(scrollTop = 0, viewportHeight = 400, contentHeight = 200)
    controller.attach(shortContent)
    assertFalse(controller.shouldFollowLatest(shortContent))

    val overflow = geometry(scrollTop = 800)
    controller.attach(overflow)
    controller.handleScroll(overflow)
    assertTrue(controller.shouldFollowLatest(overflow))
  }

  @Test
  fun `preserves the visible history anchor when long content changes height`() {
    assertEquals(580, resolveAiStreamAnchoredScrollTop(500, 12, 92, 1000))
    assertEquals(0, resolveAiStreamAnchoredScrollTop(20, 40, 0, 1000))
    assertEquals(1000, resolveAiStreamAnchoredScrollTop(980, 0, 80, 1000))
  }

  @Test
  fun `content growth does not clear the at bottom flag`() {
    val controller = controller()
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    assertTrue(controller.isAtBottom)

    controller.handleScroll(geometry(scrollTop = 800, contentHeight = 1400))
    assertTrue(controller.isAtBottom)
    assertFalse(controller.userScrollLocked)
    assertTrue(controller.syncContent(geometry(scrollTop = 800, contentHeight = 1400)))
  }

  @Test
  fun `content growth with a lagging scrollbar still follows the latest bottom`() {
    val controller = controller()
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)
    assertTrue(controller.isAtBottom)

    val grownBeforeBarMoves = geometry(scrollTop = 800, contentHeight = 1400)
    controller.handleScroll(grownBeforeBarMoves)
    assertTrue(controller.isAtBottom)
    assertFalse(controller.userScrollLocked)
    assertTrue(controller.syncContent(grownBeforeBarMoves))
  }

  @Test
  fun `fast stream growth with a lagging scrollbar still follows the latest bottom`() {
    val controller = controller()
    val start = geometry(scrollTop = 800)
    controller.attach(start)
    controller.handleScroll(start)

    controller.handleScroll(geometry(scrollTop = 800, contentHeight = 1400))
    controller.handleScroll(geometry(scrollTop = 900, contentHeight = 1800))
    val stillGrowing = geometry(scrollTop = 1100, contentHeight = 2200)
    controller.handleScroll(stillGrowing)

    assertTrue(controller.isAtBottom)
    assertFalse(controller.userScrollLocked)
    assertTrue(controller.syncContent(stillGrowing))
  }

  private fun controller(threshold: Double = AI_STREAM_SCROLL_BOTTOM_RATIO): AiStreamScrollController {
    return AiStreamScrollController(threshold = threshold)
  }

  private fun geometry(
    scrollTop: Int,
    viewportHeight: Int = 400,
    contentHeight: Int = 1200,
  ): AiStreamScrollGeometry {
    return AiStreamScrollGeometry(
      scrollTop = scrollTop,
      viewportHeight = viewportHeight,
      contentHeight = contentHeight,
    )
  }
}
