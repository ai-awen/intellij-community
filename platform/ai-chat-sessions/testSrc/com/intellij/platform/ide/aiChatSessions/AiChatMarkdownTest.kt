// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
@file:OptIn(ExperimentalJewelApi::class)

package com.intellij.platform.ide.aiChatSessions

import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.markdown.InlineMarkdown
import org.jetbrains.jewel.markdown.MarkdownBlock
import org.jetbrains.jewel.markdown.extensions.github.alerts.GitHubAlert
import org.jetbrains.jewel.markdown.extensions.github.strikethrough.GitHubStrikethroughNode
import org.jetbrains.jewel.ui.icons.AllIconsKeys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class AiChatMarkdownTest {
  @Test
  fun `parse keeps a heading and a fenced code block`() {
    val blocks = AiChatMarkdown.parse(
      """
      ## Title

      ```kotlin
      fun main() {}
      ```
      """.trimIndent()
    )
    val heading = blocks[0] as MarkdownBlock.Heading
    assertEquals(2, heading.level)
    val code = blocks[1] as MarkdownBlock.CodeBlock.FencedCodeBlock
    assertEquals("kotlin", code.language)
    assertTrue(code.content.contains("fun main()"))
  }

  @Test
  fun `parse turns a plain url into a link`() {
    val paragraph = AiChatMarkdown.parse("https://commonmark.org").single() as MarkdownBlock.Paragraph
    assertTrue(paragraph.inlineContent.any { it is InlineMarkdown.Link })
  }

  @Test
  fun `parse keeps strikethrough`() {
    val paragraph = AiChatMarkdown.parse("This is ~~gone~~.").single() as MarkdownBlock.Paragraph
    assertTrue(paragraph.inlineContent.any { it is GitHubStrikethroughNode })
  }

  @Test
  fun `parse keeps a github alert`() {
    val markdown = """
      > [!NOTE]
      > Check the canvas loop.
    """.trimIndent()
    assertTrue(AiChatMarkdown.parse(markdown).single() is GitHubAlert.Note)
  }

  @Test
  fun `parse keeps a github table`() {
    val markdown = """
      | File | Status |
      | --- | --- |
      | a.kt | ok |
    """.trimIndent()
    val block = AiChatMarkdown.parse(markdown).single()
    assertTrue(block is MarkdownBlock.CustomBlock)
    assertEquals("TableBlock", block::class.simpleName)
  }

  @Test
  fun `line count is one for empty code`() {
    assertEquals(1, AiChatMarkdown.lineCount(""))
    assertEquals(1, AiChatMarkdown.lineCount("fun main() {}"))
  }

  @Test
  fun `line count follows newlines`() {
    assertEquals(2, AiChatMarkdown.lineCount("a\nb"))
    assertEquals(3, AiChatMarkdown.lineCount("function draw() {\n  requestAnimationFrame(draw)\n}"))
  }

  @Test
  fun `line number gutter uses a shared width`() {
    assertEquals("1", AiChatMarkdown.lineNumberGutter(1))
    assertEquals("1\n2\n3", AiChatMarkdown.lineNumberGutter(3))
    assertEquals(" 9\n10", AiChatMarkdown.lineNumberGutter(10).lines().takeLast(2).joinToString("\n"))
  }

  @Test
  fun `language label maps fence aliases`() {
    assertEquals("JavaScript", AiChatMarkdown.languageLabel("js"))
    assertEquals("JavaScript", AiChatMarkdown.languageLabel("javascript extra"))
    assertEquals("Kotlin", AiChatMarkdown.languageLabel("kotlin"))
    assertEquals("zig", AiChatMarkdown.languageLabel("zig"))
  }

  @Test
  fun `language icon uses the file type for known aliases`() {
    assertEquals(AllIconsKeys.FileTypes.JavaScript, AiChatMarkdown.languageIconKey("js"))
    assertEquals(AllIconsKeys.Language.Kotlin, AiChatMarkdown.languageIconKey("kotlin extra"))
    assertEquals(AllIconsKeys.FileTypes.Text, AiChatMarkdown.languageIconKey(""))
  }

  @Test
  fun `code body keeps a bounded visible height`() {
    assertEquals(16, AiChatMarkdown.maxVisibleCodeLines())
    assertTrue(AiChatMarkdown.lineCount("a\nb\nc") < AiChatMarkdown.maxVisibleCodeLines())
  }

  @Test
  fun `thinking body keeps a bounded visible height`() {
    assertEquals(184, AiChatMarkdown.maxThinkingBodyHeight())
  }

  @Test
  fun `line count of a parsed fenced block matches the source lines`() {
    val code = AiChatMarkdown.parse(
      """
      ```js
      function draw() {
        requestAnimationFrame(draw)
      }
      ```
      """.trimIndent()
    ).single() as MarkdownBlock.CodeBlock.FencedCodeBlock
    assertEquals(3, AiChatMarkdown.lineCount(code.content))
  }

  @Test
  fun `streaming processor keeps later chunks`() {
    val processor = AiChatMarkdown.processor(streaming = true)
    processor.processMarkdownDocument("# Title")
    val blocks = processor.processMarkdownDocument("# Title\n\nMore text")
    val heading = blocks[0] as MarkdownBlock.Heading
    assertEquals(1, heading.level)
    val paragraph = blocks[1] as MarkdownBlock.Paragraph
    assertTrue(paragraph.inlineContent.isNotEmpty())
  }
}
