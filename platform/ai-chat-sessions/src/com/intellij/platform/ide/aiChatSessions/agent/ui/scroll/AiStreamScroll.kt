// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.ui.scroll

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

/**
 * Geometry of one stream scroller. Nested editor content can reuse the same values.
 */
internal data class AiStreamScrollGeometry(
  val scrollTop: Int,
  val viewportHeight: Int,
  val contentHeight: Int,
) {
  val maxScrollTop: Int
    get() = (contentHeight - viewportHeight).coerceAtLeast(0)

  val remaining: Int
    get() = contentHeight - scrollTop - viewportHeight

  val hasVerticalOverflow: Boolean
    get() = contentHeight > viewportHeight + 1

  val ratio: Double
    get() {
      val max = maxScrollTop
      if (max <= 0) {
        return 1.0
      }
      return (scrollTop.toDouble() / max).coerceIn(0.0, 1.0)
    }
}

internal const val AI_STREAM_SCROLL_BOTTOM_RATIO: Double = 0.98
internal const val AI_STREAM_SCROLL_FOLLOW_REMAINING_PX: Int = 2

internal enum class AiStreamScrollBottomMode {
  BUTTON,
  FOLLOW,
}

/**
 * Keeps a history row in place when the stream above that row changes height.
 */
internal fun resolveAiStreamAnchoredScrollTop(
  scrollTop: Int,
  previousAnchorOffset: Int,
  nextAnchorOffset: Int,
  maxScrollTop: Int,
): Int {
  return (scrollTop + nextAnchorOffset - previousAnchorOffset)
    .coerceIn(0, maxScrollTop.coerceAtLeast(0))
}

/**
 * Stream follow state for one scroller. The controller has no Swing types so nested
 * editor content can reuse it. A later change can attach the same controller to a
 * Markdown code block or a table.
 */
internal class AiStreamScrollController(
  private val autoScroll: () -> Boolean = { true },
  private val requireVerticalOverflow: () -> Boolean = { false },
  private val threshold: Double = AI_STREAM_SCROLL_BOTTOM_RATIO,
) {
  var isAtBottom: Boolean = true
    private set
  var userScrollLocked: Boolean = false
    private set
  var autoFollowPaused: Boolean = false
    private set

  private var previousScrollTop: Int = 0
  private var previousMaxScrollTop: Int = 0
  private var hasGeometry: Boolean = false

  fun attach(geometry: AiStreamScrollGeometry) {
    remember(geometry)
  }

  fun handleScroll(geometry: AiStreamScrollGeometry) {
    val nextScrollTop = geometry.scrollTop
    val nextMaxScrollTop = geometry.maxScrollTop
    val scrollingUp = hasGeometry && nextScrollTop < previousScrollTop
    val scrollingDown = hasGeometry && nextScrollTop > previousScrollTop
    val clampedByLayout = scrollingUp && nextMaxScrollTop < previousMaxScrollTop
    val contentGrew = hasGeometry && nextMaxScrollTop > previousMaxScrollTop
    remember(geometry)
    if (scrollingUp && !clampedByLayout && !contentGrew) {
      lockUserHistoryScroll(geometry)
    }
    if (contentGrew && !userScrollLocked) {
      isAtBottom = true
    }

    val nextAtBottom = resolveAtBottom(geometry, AiStreamScrollBottomMode.BUTTON)
    val nextAtBottomForUnlock = resolveAtBottom(geometry, AiStreamScrollBottomMode.FOLLOW)
    if (nextAtBottom) {
      isAtBottom = true
    }
    if (userScrollLocked) {
      if (scrollingDown && nextAtBottomForUnlock) {
        userScrollLocked = false
        isAtBottom = true
      }
      return
    }
    if (contentGrew) {
      isAtBottom = true
      return
    }
    if (nextAtBottom || !isAtBottom) {
      isAtBottom = nextAtBottom
    }
  }

  fun lockUserHistoryScroll(geometry: AiStreamScrollGeometry) {
    userScrollLocked = true
    if (!resolveAtBottom(geometry, AiStreamScrollBottomMode.BUTTON)) {
      isAtBottom = false
    }
  }

  fun pauseAutoFollow() {
    autoFollowPaused = true
  }

  fun resumeAutoFollow() {
    autoFollowPaused = false
  }

  /**
   * Marks the scroller as attached to the latest content. Call this before the view
   * moves so content that arrives during the move still follows the bottom.
   */
  fun requestScrollToBottom() {
    userScrollLocked = false
    isAtBottom = true
  }

  fun shouldFollowLatest(geometry: AiStreamScrollGeometry): Boolean {
    if (!autoScroll() || !isAtBottom || autoFollowPaused || userScrollLocked) {
      return false
    }
    if (requireVerticalOverflow() && !geometry.hasVerticalOverflow) {
      return false
    }
    return true
  }

  /**
   * Updates follow state after the content size changes. Returns true when the view
   * must move to the latest bottom.
   */
  fun syncContent(geometry: AiStreamScrollGeometry): Boolean {
    if (userScrollLocked) {
      val nextAtBottom = resolveAtBottom(geometry, AiStreamScrollBottomMode.FOLLOW)
      if (nextAtBottom) {
        isAtBottom = true
      }
      else {
        isAtBottom = false
      }
      return false
    }
    return shouldFollowLatest(geometry)
  }

  fun resolveAtBottom(
    geometry: AiStreamScrollGeometry,
    mode: AiStreamScrollBottomMode,
  ): Boolean {
    if (threshold >= 1.0) {
      return geometry.remaining <= threshold
    }
    if (mode == AiStreamScrollBottomMode.BUTTON) {
      return geometry.ratio >= threshold
    }
    return geometry.remaining <= AI_STREAM_SCROLL_FOLLOW_REMAINING_PX
  }

  private fun remember(geometry: AiStreamScrollGeometry) {
    previousScrollTop = geometry.scrollTop
    previousMaxScrollTop = geometry.maxScrollTop
    hasGeometry = true
  }
}
