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

import coil3.PlatformContext
import com.intellij.openapi.ide.CopyPasteManager
import org.jetbrains.jewel.bridge.icon.fromPlatformIcon
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.markdown.extensions.images.Coil3ImageRendererExtension
import org.jetbrains.jewel.markdown.processing.MarkdownProcessor
import java.awt.datatransfer.StringSelection

/**
 * Builds the Jewel Markdown processor that the chat uses.
 *
 * The chat stays a Swing feature. This object only parses Markdown into Jewel blocks.
 */
internal object AiChatMarkdown {
  private val imageRendererLock = Any()

  @Volatile
  private var imageRenderer: Coil3ImageRendererExtension? = null

  /**
   * Returns a processor for one chat row.
   *
   * Streaming rows keep one instance and reuse its edit cache. Static rows use a
   * standalone processor. Do not share one processor across unrelated rows.
   */
  fun processor(streaming: Boolean): MarkdownProcessor {
    return AiChatMarkdownProcessor.create(streaming)
  }

  fun parse(rawMarkdown: String) = AiChatMarkdownProcessor.parse(rawMarkdown)

  /** The fallback height for a thinking card body before its window is laid out. */
  fun maxThinkingBodyHeight(): Int = 184

  /**
   * Returns the number of source lines in a code block.
   *
   * An empty block still has one line. The processor already drops a trailing newline.
   */
  fun lineCount(content: String): Int = content.count { it == '\n' } + 1

  /**
   * Returns the number of code lines that stay visible without a vertical scroll.
   *
   * A taller block keeps the toolbar and the gutter in place and scrolls the source.
   */
  fun maxVisibleCodeLines(): Int = 16

  /**
   * Returns one-based line numbers for a code gutter.
   *
   * The numbers use a shared width so a ten-line block still aligns.
   */
  fun lineNumberGutter(lineCount: Int): String {
    val count = lineCount.coerceAtLeast(1)
    val width = count.toString().length
    return buildString(count * (width + 1)) {
      for (line in 1..count) {
        if (line > 1) append('\n')
        append(line.toString().padStart(width))
      }
    }
  }

  /** Copies the code-block source to the system clipboard. */
  fun copyCode(content: String) {
    CopyPasteManager.getInstance().setContents(StringSelection(content))
  }

  fun imageRenderer(context: PlatformContext): Coil3ImageRendererExtension {
    imageRenderer?.let { return it }
    synchronized(imageRendererLock) {
      imageRenderer?.let { return it }
      return Coil3ImageRendererExtension.withDefaultLoader(context).also { imageRenderer = it }
    }
  }
}
