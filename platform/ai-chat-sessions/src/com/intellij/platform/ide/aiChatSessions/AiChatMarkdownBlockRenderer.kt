// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
@file:OptIn(ExperimentalJewelApi::class)

package com.intellij.platform.ide.aiChatSessions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.foundation.code.highlighting.LocalCodeHighlighter
import org.jetbrains.jewel.foundation.modifier.thenIf
import org.jetbrains.jewel.foundation.theme.LocalContentColor
import org.jetbrains.jewel.markdown.MarkdownBlock.CodeBlock.FencedCodeBlock
import org.jetbrains.jewel.markdown.MarkdownBlock.CodeBlock.IndentedCodeBlock
import org.jetbrains.jewel.markdown.extensions.MarkdownRendererExtension
import org.jetbrains.jewel.markdown.rendering.DefaultMarkdownBlockRenderer
import org.jetbrains.jewel.markdown.rendering.InlineMarkdownRenderer
import org.jetbrains.jewel.markdown.rendering.MarkdownBlockRenderer
import org.jetbrains.jewel.markdown.rendering.MarkdownStyling
import org.jetbrains.jewel.markdown.rendering.MarkdownStyling.Code.Fenced.InfoPosition
import org.jetbrains.jewel.ui.component.Text

private const val DISABLED_CODE_ALPHA = .5f
private val LINE_NUMBER_GUTTER_GAP = 8.dp
private const val LINE_NUMBER_ALPHA = 0.45f

/**
 * Renders chat Markdown and shows a line number for each line in a code block.
 */
internal class AiChatMarkdownBlockRenderer(
  rootStyling: MarkdownStyling,
  rendererExtensions: List<MarkdownRendererExtension>,
  inlineRenderer: InlineMarkdownRenderer,
) : DefaultMarkdownBlockRenderer(rootStyling, rendererExtensions, inlineRenderer) {
  @Composable
  override fun RenderIndentedCodeBlock(
    block: IndentedCodeBlock,
    styling: MarkdownStyling.Code.Indented,
    enabled: Boolean,
    modifier: Modifier,
  ) {
    MaybeScrollingContainer(
      isScrollable = styling.scrollsHorizontally,
      modifier
        .background(styling.background, styling.shape)
        .border(styling.borderWidth, styling.borderColor, styling.shape)
        .thenIf(styling.fillWidth) { fillMaxWidth() }
        .thenIf(!enabled) { alpha(DISABLED_CODE_ALPHA) },
    ) {
      CodeWithLineNumbers(
        content = block.content,
        highlightedCode = AnnotatedString(block.content),
        textStyle = styling.editorTextStyle,
        textAlign = TextAlign.Start,
        modifier = Modifier.padding(styling.padding),
      )
    }
  }

  @Composable
  override fun RenderFencedCodeBlock(
    block: FencedCodeBlock,
    styling: MarkdownStyling.Code.Fenced,
    enabled: Boolean,
    modifier: Modifier,
  ) {
    val language = block.language.orEmpty()
    MaybeScrollingContainer(
      isScrollable = styling.scrollsHorizontally,
      modifier
        .background(styling.background, styling.shape)
        .border(styling.borderWidth, styling.borderColor, styling.shape)
        .thenIf(styling.fillWidth) { fillMaxWidth() }
        .thenIf(!enabled) { alpha(DISABLED_CODE_ALPHA) },
    ) {
      Column(Modifier.padding(styling.padding)) {
        if (isInfoTop(styling.infoPosition)) {
          FencedBlockInfo(language, styling)
        }
        HighlightedCodeWithLineNumbers(block.content, language, styling.editorTextStyle, TextAlign.Start)
        if (isInfoBottom(styling.infoPosition)) {
          FencedBlockInfo(language, styling)
        }
      }
    }
  }

  override fun createCopy(
    rootStyling: MarkdownStyling?,
    rendererExtensions: List<MarkdownRendererExtension>?,
    inlineRenderer: InlineMarkdownRenderer?,
  ): MarkdownBlockRenderer = AiChatMarkdownBlockRenderer(
    rootStyling ?: this.rootStyling,
    rendererExtensions ?: this.rendererExtensions,
    inlineRenderer ?: this.inlineRenderer,
  )

  override operator fun plus(extension: MarkdownRendererExtension): MarkdownBlockRenderer {
    return AiChatMarkdownBlockRenderer(rootStyling, rendererExtensions + extension, inlineRenderer)
  }
}

@Composable
private fun FencedBlockInfo(language: String, styling: MarkdownStyling.Code.Fenced) {
  if (language.isEmpty()) return
  Column(
    Modifier.fillMaxWidth().padding(styling.infoPadding),
    horizontalAlignment = infoHorizontalAlignment(styling.infoPosition),
  ) {
    DisableSelection {
      Text(
        text = language,
        style = styling.infoTextStyle,
        color = styling.infoTextStyle.color.takeOrElse { LocalContentColor.current },
        modifier = Modifier.focusProperties { canFocus = false },
        textAlign = TextAlign.Start,
      )
    }
  }
}

@Composable
private fun HighlightedCodeWithLineNumbers(
  content: String,
  language: String,
  textStyle: TextStyle,
  textAlign: TextAlign,
) {
  val highlighter = LocalCodeHighlighter.current
  val highlightedCode by remember(content, language, highlighter) { highlighter.highlight(content, language) }
    .collectAsState(AnnotatedString(content))
  CodeWithLineNumbers(
    content = content,
    highlightedCode = highlightedCode,
    textStyle = textStyle,
    textAlign = textAlign,
  )
}

@Composable
private fun CodeWithLineNumbers(
  content: String,
  highlightedCode: AnnotatedString,
  textStyle: TextStyle,
  textAlign: TextAlign,
  modifier: Modifier = Modifier,
) {
  val lineCount = AiChatMarkdown.lineCount(content)
  val gutterText = AiChatMarkdown.lineNumberGutter(lineCount)
  val numberColor = textStyle.color.takeOrElse { LocalContentColor.current }.copy(alpha = LINE_NUMBER_ALPHA)
  val gutterDescription = AiChatSessionsBundle.message("editor.code.line.numbers.accessible.name", lineCount)
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(LINE_NUMBER_GUTTER_GAP), verticalAlignment = Alignment.Top) {
    DisableSelection {
      Text(
        text = gutterText,
        style = textStyle,
        color = numberColor,
        textAlign = TextAlign.End,
        softWrap = false,
        modifier = Modifier
          .focusProperties { canFocus = false }
          .semantics { contentDescription = gutterDescription },
      )
    }
    Text(
      text = highlightedCode,
      style = textStyle,
      color = textStyle.color.takeOrElse { LocalContentColor.current },
      modifier = Modifier
        .focusProperties { canFocus = false }
        .pointerHoverIcon(PointerIcon.Default, overrideDescendants = true),
      textAlign = textAlign,
      softWrap = false,
    )
  }
}

private fun isInfoTop(position: InfoPosition): Boolean {
  return position == InfoPosition.TopStart || position == InfoPosition.TopCenter || position == InfoPosition.TopEnd
}

private fun isInfoBottom(position: InfoPosition): Boolean {
  return position == InfoPosition.BottomStart || position == InfoPosition.BottomCenter || position == InfoPosition.BottomEnd
}

private fun infoHorizontalAlignment(position: InfoPosition): Alignment.Horizontal {
  return when (position) {
    InfoPosition.TopStart, InfoPosition.BottomStart -> Alignment.Start
    InfoPosition.TopCenter, InfoPosition.BottomCenter -> Alignment.CenterHorizontally
    InfoPosition.TopEnd, InfoPosition.BottomEnd -> Alignment.End
    InfoPosition.Hide -> Alignment.Start
  }
}
