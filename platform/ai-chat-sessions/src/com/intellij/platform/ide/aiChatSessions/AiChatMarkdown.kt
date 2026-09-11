// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
@file:OptIn(ExperimentalJewelApi::class)

package com.intellij.platform.ide.aiChatSessions

import coil3.PlatformContext
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.markdown.MarkdownBlock
import org.jetbrains.jewel.markdown.MarkdownMode
import org.jetbrains.jewel.markdown.extensions.MarkdownProcessorExtension
import org.jetbrains.jewel.markdown.extensions.autolink.AutolinkProcessorExtension
import org.jetbrains.jewel.markdown.extensions.github.alerts.GitHubAlertProcessorExtension
import org.jetbrains.jewel.markdown.extensions.github.strikethrough.GitHubStrikethroughProcessorExtension
import org.jetbrains.jewel.markdown.extensions.github.tables.GitHubTableProcessorExtension
import org.jetbrains.jewel.markdown.extensions.images.Coil3ImageRendererExtension
import org.jetbrains.jewel.markdown.processing.MarkdownProcessor

/**
 * Builds the Jewel Markdown processor that the chat uses.
 *
 * The chat stays a Swing feature. This object only parses Markdown into Jewel blocks.
 */
internal object AiChatMarkdown {
  val processorExtensions: List<MarkdownProcessorExtension> = listOf(
    GitHubAlertProcessorExtension,
    GitHubTableProcessorExtension,
    GitHubStrikethroughProcessorExtension(),
    AutolinkProcessorExtension,
  )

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
    val mode = if (streaming) MarkdownMode.EditorPreview(null) else MarkdownMode.Standalone
    return MarkdownProcessor(
      extensions = processorExtensions,
      markdownMode = mode,
      parseEmbeddedHtml = true,
    )
  }

  fun parse(rawMarkdown: String): List<MarkdownBlock> = processor(streaming = false).processMarkdownDocument(rawMarkdown)

  /**
   * Returns the number of source lines in a code block.
   *
   * An empty block still has one line. The processor already drops a trailing newline.
   */
  fun lineCount(content: String): Int = content.count { it == '\n' } + 1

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

  fun imageRenderer(context: PlatformContext): Coil3ImageRendererExtension {
    imageRenderer?.let { return it }
    synchronized(imageRendererLock) {
      imageRenderer?.let { return it }
      return Coil3ImageRendererExtension.withDefaultLoader(context).also { imageRenderer = it }
    }
  }
}
