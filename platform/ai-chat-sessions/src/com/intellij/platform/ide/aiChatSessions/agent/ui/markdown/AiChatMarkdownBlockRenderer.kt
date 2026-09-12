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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.delay
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.foundation.code.highlighting.LocalCodeHighlighter
import org.jetbrains.jewel.foundation.modifier.thenIf
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.foundation.theme.LocalContentColor
import org.jetbrains.jewel.markdown.MarkdownBlock.CodeBlock.FencedCodeBlock
import org.jetbrains.jewel.markdown.MarkdownBlock.CodeBlock.IndentedCodeBlock
import org.jetbrains.jewel.markdown.extensions.MarkdownRendererExtension
import org.jetbrains.jewel.markdown.rendering.DefaultMarkdownBlockRenderer
import org.jetbrains.jewel.markdown.rendering.InlineMarkdownRenderer
import org.jetbrains.jewel.markdown.rendering.MarkdownBlockRenderer
import org.jetbrains.jewel.markdown.rendering.MarkdownStyling
import org.jetbrains.jewel.ui.component.HorizontallyScrollableContainer
import org.jetbrains.jewel.ui.component.Icon
import org.jetbrains.jewel.ui.component.IconButton
import org.jetbrains.jewel.ui.component.Text
import org.jetbrains.jewel.ui.component.VerticallyScrollableContainer
import org.jetbrains.jewel.ui.icons.AllIconsKeys
import org.jetbrains.jewel.ui.theme.transparentIconButtonStyle

private const val DISABLED_CODE_ALPHA = .5f
private val LINE_NUMBER_GUTTER_GAP = 8.dp
private const val LINE_NUMBER_ALPHA = 0.45f
private const val COPIED_FEEDBACK_MS: Long = 1500
private val CODE_TOOLBAR_BOTTOM_GAP = 8.dp
private val LANGUAGE_ICON_SIZE = 16.dp
private val LANGUAGE_ICON_GAP = 6.dp
private val CODE_LINE_HEIGHT = 20.dp
private val CODE_BODY_MAX_HEIGHT = CODE_LINE_HEIGHT * AiChatMarkdown.maxVisibleCodeLines()

/**
 * Renders chat Markdown code blocks with a language toolbar, a copy action, and line numbers.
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
    CodeBlockFrame(
      language = "",
      content = block.content,
      highlightedCode = AnnotatedString(block.content),
      toolbarTextStyle = styling.editorTextStyle,
      editorTextStyle = styling.editorTextStyle,
      padding = styling.padding,
      modifier = modifier
        .background(styling.background, styling.shape)
        .border(styling.borderWidth, styling.borderColor, styling.shape)
        .thenIf(styling.fillWidth) { fillMaxWidth() }
        .thenIf(!enabled) { alpha(DISABLED_CODE_ALPHA) },
    )
  }

  @Composable
  override fun RenderFencedCodeBlock(
    block: FencedCodeBlock,
    styling: MarkdownStyling.Code.Fenced,
    enabled: Boolean,
    modifier: Modifier,
  ) {
    val language = block.language.orEmpty()
    val highlighter = LocalCodeHighlighter.current
    val highlightedCode by remember(block.content, language, highlighter) {
      highlighter.highlight(block.content, language)
    }.collectAsState(AnnotatedString(block.content))
    CodeBlockFrame(
      language = language,
      content = block.content,
      highlightedCode = highlightedCode,
      toolbarTextStyle = styling.infoTextStyle,
      editorTextStyle = styling.editorTextStyle,
      padding = styling.padding,
      modifier = modifier
        .background(styling.background, styling.shape)
        .border(styling.borderWidth, styling.borderColor, styling.shape)
        .thenIf(styling.fillWidth) { fillMaxWidth() }
        .thenIf(!enabled) { alpha(DISABLED_CODE_ALPHA) },
    )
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
private fun CodeBlockFrame(
  language: String,
  content: String,
  highlightedCode: AnnotatedString,
  toolbarTextStyle: TextStyle,
  editorTextStyle: TextStyle,
  padding: PaddingValues,
  modifier: Modifier,
) {
  Column(
    modifier.padding(padding),
  ) {
    CodeToolbar(language = language, content = content, textStyle = toolbarTextStyle)
    CodeBody(
      content = content,
      highlightedCode = highlightedCode,
      textStyle = editorTextStyle,
    )
  }
}

@Composable
private fun CodeToolbar(language: String, content: String, textStyle: TextStyle) {
  val label = AiChatCodeLanguage.label(language)
  var copied by remember { mutableStateOf(false) }
  LaunchedEffect(copied) {
    if (!copied) return@LaunchedEffect
    delay(COPIED_FEEDBACK_MS)
    copied = false
  }
  val copyDescription = if (copied) {
    AiChatSessionsBundle.message("editor.code.copied.tooltip")
  }
  else {
    AiChatSessionsBundle.message("editor.code.copy.tooltip")
  }
  DisableSelection {
    Row(
      Modifier.fillMaxWidth().padding(bottom = CODE_TOOLBAR_BOTTOM_GAP),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(LANGUAGE_ICON_GAP),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          key = AiChatCodeLanguage.iconKey(language),
          contentDescription = label,
          modifier = Modifier.size(LANGUAGE_ICON_SIZE),
        )
        Text(
          text = label,
          style = textStyle,
          color = textStyle.color.takeOrElse { LocalContentColor.current },
          modifier = Modifier.focusProperties { canFocus = false },
          textAlign = TextAlign.Start,
        )
      }
      IconButton(
        onClick = {
          AiChatMarkdown.copyCode(content)
          copied = true
        },
        enabled = true,
        focusable = true,
        style = JewelTheme.transparentIconButtonStyle,
      ) {
        Icon(
          key = if (copied) AllIconsKeys.General.InspectionsOK else AllIconsKeys.Actions.Copy,
          contentDescription = copyDescription,
        )
      }
    }
  }
}

@Composable
private fun CodeBody(
  content: String,
  highlightedCode: AnnotatedString,
  textStyle: TextStyle,
) {
  val lineCount = AiChatMarkdown.lineCount(content)
  val gutterText = AiChatMarkdown.lineNumberGutter(lineCount)
  val numberColor = textStyle.color.takeOrElse { LocalContentColor.current }.copy(alpha = LINE_NUMBER_ALPHA)
  val gutterDescription = AiChatSessionsBundle.message("editor.code.line.numbers.accessible.name", lineCount)
  VerticallyScrollableContainer(
    modifier = Modifier.fillMaxWidth().heightIn(max = CODE_BODY_MAX_HEIGHT),
  ) {
    Row(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(LINE_NUMBER_GUTTER_GAP),
      verticalAlignment = Alignment.Top,
    ) {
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
      HorizontallyScrollableContainer(Modifier.weight(1f, fill = true)) {
        Text(
          text = highlightedCode,
          style = textStyle,
          color = textStyle.color.takeOrElse { LocalContentColor.current },
          modifier = Modifier
            .focusProperties { canFocus = false }
            .pointerHoverIcon(PointerIcon.Default, overrideDescendants = true),
          textAlign = TextAlign.Start,
          softWrap = false,
        )
      }
    }
  }
}
