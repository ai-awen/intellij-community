// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
@file:OptIn(ExperimentalJewelApi::class)

package com.intellij.platform.ide.aiChatSessions.agent.ui.markdown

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

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import coil3.compose.LocalPlatformContext
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.project.Project
import com.intellij.ui.scale.JBUIScale
import com.intellij.util.ui.JBUI
import org.jetbrains.jewel.bridge.JewelComposePanel
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.foundation.LocalComponent
import org.jetbrains.jewel.foundation.enableNewSwingCompositing
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.intui.markdown.bridge.ProvideMarkdownStyling
import org.jetbrains.jewel.intui.markdown.bridge.styling.create
import org.jetbrains.jewel.intui.markdown.bridge.styling.extensions.github.alerts.create
import org.jetbrains.jewel.intui.markdown.bridge.styling.extensions.github.tables.create
import org.jetbrains.jewel.markdown.Markdown
import org.jetbrains.jewel.markdown.MarkdownBlock
import org.jetbrains.jewel.markdown.MarkdownMode
import org.jetbrains.jewel.markdown.extensions.github.alerts.AlertStyling
import org.jetbrains.jewel.markdown.extensions.github.alerts.GitHubAlertRendererExtension
import org.jetbrains.jewel.markdown.extensions.github.strikethrough.GitHubStrikethroughRendererExtension
import org.jetbrains.jewel.markdown.extensions.github.tables.GfmTableStyling
import org.jetbrains.jewel.markdown.extensions.github.tables.GitHubTableRendererExtension
import org.jetbrains.jewel.markdown.processing.MarkdownProcessor
import org.jetbrains.jewel.markdown.rendering.InlineMarkdownRenderer
import org.jetbrains.jewel.markdown.rendering.MarkdownStyling
import org.jetbrains.jewel.markdown.rendering.create
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Rectangle
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Scrollable
import javax.swing.SwingUtilities

/**
 * Hosts Jewel Markdown in a Swing chat row.
 *
 * Parse the Markdown before composition. Call [setMarkdown] to replace the blocks of this row.
 * The host reports the height of the Compose content so the stream can lay out the row.
 */
internal class AiChatMarkdownView(
  private val project: Project,
  initialText: String,
  streaming: Boolean = false,
) {
  private val processor: MarkdownProcessor = AiChatMarkdown.processor(streaming)
  private var content by mutableStateOf(Content(initialText, processor.processMarkdownDocument(initialText)))
  private var measuredHeight: Int = JBUI.scale(32)
  private var heightCallback: ((Int) -> Unit)? = null

  private val composePanel: JComponent

  val component: JComponent

  init {
    enableNewSwingCompositing()
    composePanel = JewelComposePanel {
      MarkdownContent()
    }.apply {
      isOpaque = false
      minimumSize = Dimension(0, 0)
    }
    component = object : JPanel(BorderLayout()), Scrollable {
      override fun getPreferredSize(): Dimension = Dimension(widthHint(), measuredHeight)

      override fun getMinimumSize(): Dimension = Dimension(0, measuredHeight)

      override fun getPreferredScrollableViewportSize(): Dimension = preferredSize

      override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int = JBUI.scale(16)

      override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int = visibleRect.height

      override fun getScrollableTracksViewportWidth(): Boolean = true

      override fun getScrollableTracksViewportHeight(): Boolean = false
    }.apply {
      isOpaque = false
      add(composePanel, BorderLayout.CENTER)
      accessibleContext.accessibleName = accessibleName(initialText)
    }
  }

  fun onHeightChanged(callback: (Int) -> Unit) {
    heightCallback = callback
  }

  fun setMarkdown(text: String) {
    if (content.raw == text) return
    content = Content(text, processor.processMarkdownDocument(text))
    component.accessibleContext.accessibleName = accessibleName(text)
    if (text.isEmpty()) {
      applyMeasuredHeight(JBUI.scale(16), allowShrink = true)
    }
  }

  private fun widthHint(): Int {
    var current: Component? = component.parent
    while (current != null) {
      if (current.width > 0) return current.width
      current = current.parent
    }
    return JBUI.scale(200)
  }

  private fun applyMeasuredHeight(height: Int, allowShrink: Boolean = true) {
    val next = height.coerceAtLeast(JBUI.scale(16))
    if (!allowShrink && next <= measuredHeight) return
    if (next == measuredHeight) return
    measuredHeight = next
    SwingUtilities.invokeLater {
      component.invalidate()
      var ancestor: Component? = component
      while (ancestor != null) {
        ancestor.revalidate()
        ancestor = ancestor.parent
      }
      heightCallback?.invoke(next)
    }
  }

  @Composable
  private fun MarkdownContent() {
    val current = content
    val markdownStyling = remember(JewelTheme.instanceUuid) { MarkdownStyling.create() }
    val coilContext = LocalPlatformContext.current
    val rendererExtensions = remember(markdownStyling, coilContext) {
      listOf(
        GitHubTableRendererExtension(GfmTableStyling.create(), markdownStyling),
        GitHubAlertRendererExtension(AlertStyling.create(), markdownStyling),
        GitHubStrikethroughRendererExtension,
        AiChatMarkdown.imageRenderer(coilContext),
      )
    }
    val blockRenderer = remember(markdownStyling, rendererExtensions) {
      AiChatMarkdownBlockRenderer(
        markdownStyling,
        rendererExtensions,
        InlineMarkdownRenderer.create(rendererExtensions),
      )
    }
    val host = LocalComponent.current
    ProvideMarkdownStyling(
      project = project,
      markdownStyling = markdownStyling,
      markdownMode = MarkdownMode.Standalone,
      markdownProcessor = processor,
      markdownBlockRenderer = blockRenderer,
    ) {
      Markdown(
        markdownBlocks = current.blocks,
        markdown = current.raw,
        modifier = Modifier.fillMaxWidth().reportContentHeight(host) { applyMeasuredHeight(it) },
        selectable = true,
        enabled = true,
        onUrlClick = { url -> BrowserUtil.open(url) },
        blockRenderer = blockRenderer,
      )
    }
  }

  private data class Content(val raw: String, val blocks: List<MarkdownBlock>)
}

private fun accessibleName(text: String): String {
  return text.ifEmpty { AiChatSessionsBundle.message("editor.markdown.accessible.name") }
}

@Composable
private fun Modifier.reportContentHeight(host: JComponent, onHeight: (Int) -> Unit): Modifier {
  val lastHeight = remember { intArrayOf(-1) }
  return this.layout { measurable, constraints ->
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
    val boundedWidth = width.coerceAtLeast(0)
    val placeable = measurable.measure(
      Constraints(
        minWidth = boundedWidth,
        maxWidth = if (boundedWidth > 0) boundedWidth else Constraints.Infinity,
        minHeight = 0,
        maxHeight = Constraints.Infinity,
      )
    )
    val scale = JBUIScale.sysScale(host)
    val height = (placeable.height / scale).toInt()
    if (height != lastHeight[0]) {
      lastHeight[0] = height
      onHeight(height)
    }
    layout(placeable.width, placeable.height) {
      placeable.placeRelative(0, 0)
    }
  }
}
