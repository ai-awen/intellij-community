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

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.ui.ScrollPaneFactory
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Component
import java.awt.FlowLayout
import java.awt.Point
import java.awt.event.AdjustmentListener
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.MouseWheelEvent
import java.awt.event.MouseWheelListener
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.SwingUtilities

/**
 * One stream scroller. Nested editor content can wrap a code block or a table with
 * the same class. Set [containOverscroll] so an inner wheel move does not lock the
 * outer stream.
 */
internal class AiStreamScroller(
  content: JComponent,
  disposable: Disposable? = null,
  autoScroll: () -> Boolean = { true },
  requireVerticalOverflow: () -> Boolean = { false },
  threshold: Double = AI_STREAM_SCROLL_BOTTOM_RATIO,
  private val containOverscroll: Boolean = false,
  jumpToBottomButton: JComponent? = null,
  private val onAtBottomChanged: (Boolean) -> Unit = {},
) {
  private val controller = AiStreamScrollController(
    autoScroll = autoScroll,
    requireVerticalOverflow = requireVerticalOverflow,
    threshold = threshold,
  )
  private var lastReportedAtBottom: Boolean = true
  private var historyAnchor: HistoryAnchor? = null
  private var remainingSettlePasses: Int = 0
  private var settleQueued: Boolean = false
  private var applyingProgrammaticScroll: Boolean = false

  val scrollPane: JScrollPane = ScrollPaneFactory.createScrollPane(content, true).apply {
    horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
    verticalScrollBarPolicy = JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
  }

  private val jumpRow: JComponent? = jumpToBottomButton?.let { button ->
    JPanel(FlowLayout(FlowLayout.CENTER, 0, JBUI.scale(4))).apply {
      isOpaque = false
      isVisible = false
      add(button)
    }
  }

  val component: JComponent = if (jumpRow != null) {
    JPanel(BorderLayout()).apply {
      isOpaque = false
      add(scrollPane, BorderLayout.CENTER)
      add(jumpRow, BorderLayout.SOUTH)
    }
  }
  else {
    scrollPane
  }

  val isAtBottom: Boolean
    get() = controller.isAtBottom

  val userScrollLocked: Boolean
    get() = controller.userScrollLocked

  private val adjustmentListener = AdjustmentListener {
    if (applyingProgrammaticScroll) {
      return@AdjustmentListener
    }
    handleUserOrLayoutScroll()
  }
  private val wheelListener = MouseWheelListener { event -> handleWheel(event) }
  private val resizeListener = object : ComponentAdapter() {
    override fun componentResized(e: ComponentEvent) {
      requestContentSync()
    }
  }

  init {
    val bar = scrollPane.verticalScrollBar
    bar.addAdjustmentListener(adjustmentListener)
    scrollPane.addMouseWheelListener(wheelListener)
    content.addComponentListener(resizeListener)
    scrollPane.viewport.addComponentListener(resizeListener)
    controller.attach(geometry())
    notifyAtBottomChanged()
    if (disposable != null) {
      Disposer.register(disposable) {
        bar.removeAdjustmentListener(adjustmentListener)
        scrollPane.removeMouseWheelListener(wheelListener)
        content.removeComponentListener(resizeListener)
        scrollPane.viewport.removeComponentListener(resizeListener)
      }
    }
  }

  fun scrollToBottom() {
    controller.requestScrollToBottom()
    historyAnchor = null
    moveToBottom()
    notifyAtBottomChanged()
  }

  fun requestContentSync() {
    queueContentSync(extraPasses = 0)
  }

  /**
   * Waits for Compose or another nested renderer to report a new height, then
   * follows the latest content across several layout passes.
   */
  fun requestContentSyncAfterLayout() {
    queueContentSync(extraPasses = STREAM_SCROLL_SETTLE_PASSES)
  }

  private fun queueContentSync(extraPasses: Int) {
    remainingSettlePasses = remainingSettlePasses.coerceAtLeast(extraPasses.coerceAtLeast(1))
    if (settleQueued) {
      return
    }
    settleQueued = true
    runSettlePass()
  }

  private fun runSettlePass() {
    SwingUtilities.invokeLater {
      syncContentNow()
      remainingSettlePasses -= 1
      if (remainingSettlePasses > 0) {
        runSettlePass()
      }
      else {
        settleQueued = false
      }
    }
  }

  fun lockUserHistoryScroll() {
    val current = geometry()
    if (current.scrollTop <= 0) {
      return
    }
    controller.lockUserHistoryScroll(current)
    captureHistoryAnchor()
    notifyAtBottomChanged()
  }

  private fun syncContentNow() {
    val current = geometry()
    if (controller.userScrollLocked) {
      preserveHistoryAnchor(current)
    }
    if (controller.syncContent(geometry())) {
      moveToBottom()
    }
    notifyAtBottomChanged()
  }

  private fun handleUserOrLayoutScroll() {
    val current = geometry()
    controller.handleScroll(current)
    if (controller.userScrollLocked) {
      if (controller.isAtBottom) {
        historyAnchor = null
      }
      else {
        captureHistoryAnchor()
      }
    }
    else {
      historyAnchor = null
    }
    notifyAtBottomChanged()
  }

  private fun handleWheel(event: MouseWheelEvent) {
    if (containOverscroll) {
      event.consume()
    }
    if (isUpwardWheel(event) && geometry().scrollTop > 0) {
      lockUserHistoryScroll()
    }
  }

  private fun moveToBottom() {
    val bar = scrollPane.verticalScrollBar
    applyingProgrammaticScroll = true
    try {
      bar.value = bar.maximum
    }
    finally {
      applyingProgrammaticScroll = false
    }
    controller.attach(geometry())
  }

  private fun geometry(): AiStreamScrollGeometry {
    val bar = scrollPane.verticalScrollBar
    val viewportHeight = scrollPane.viewport.extentSize.height.coerceAtLeast(bar.visibleAmount)
    val contentHeight = scrollPane.viewport.viewSize.height.coerceAtLeast(bar.maximum)
    return AiStreamScrollGeometry(
      scrollTop = bar.value,
      viewportHeight = viewportHeight,
      contentHeight = contentHeight,
    )
  }

  private fun notifyAtBottomChanged() {
    val atBottom = controller.isAtBottom
    if (atBottom != lastReportedAtBottom) {
      lastReportedAtBottom = atBottom
      jumpRow?.isVisible = !atBottom
      onAtBottomChanged(atBottom)
    }
  }

  private fun captureHistoryAnchor() {
    val viewport = scrollPane.viewport
    val view = viewport.view as? JComponent ?: return
    if (viewport.width <= 0 || viewport.height <= 0) {
      historyAnchor = null
      return
    }
    val sample = SwingUtilities.convertPoint(viewport, Point(viewport.width / 2, 1), view)
    val target = SwingUtilities.getDeepestComponentAt(view, sample.x, sample.y) ?: return
    val offset = SwingUtilities.convertPoint(target, Point(0, 0), viewport).y
    historyAnchor = HistoryAnchor(target, offset, viewport.viewPosition.y)
  }

  private fun preserveHistoryAnchor(current: AiStreamScrollGeometry) {
    val anchor = historyAnchor ?: run {
      captureHistoryAnchor()
      return
    }
    val viewport = scrollPane.viewport
    if (!anchor.component.isShowing || !SwingUtilities.isDescendingFrom(anchor.component, viewport.view)) {
      captureHistoryAnchor()
      return
    }
    if (kotlin.math.abs(current.scrollTop - anchor.scrollTop) > 0) {
      captureHistoryAnchor()
      return
    }
    val nextOffset = SwingUtilities.convertPoint(anchor.component, Point(0, 0), viewport).y
    val nextScrollTop = resolveAiStreamAnchoredScrollTop(
      scrollTop = current.scrollTop,
      previousAnchorOffset = anchor.offset,
      nextAnchorOffset = nextOffset,
      maxScrollTop = current.maxScrollTop,
    )
    if (nextScrollTop != current.scrollTop) {
      applyingProgrammaticScroll = true
      try {
        viewport.viewPosition = Point(0, nextScrollTop)
      }
      finally {
        applyingProgrammaticScroll = false
      }
      controller.attach(geometry())
    }
    historyAnchor = HistoryAnchor(anchor.component, nextOffset - (nextScrollTop - current.scrollTop), nextScrollTop)
  }

  private data class HistoryAnchor(
    val component: Component,
    val offset: Int,
    val scrollTop: Int,
  )
}

private const val STREAM_SCROLL_SETTLE_PASSES: Int = 8

private fun isUpwardWheel(event: MouseWheelEvent): Boolean {
  return event.preciseWheelRotation < 0 || event.unitsToScroll < 0
}
