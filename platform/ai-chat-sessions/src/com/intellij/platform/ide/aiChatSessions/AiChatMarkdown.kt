// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
@file:OptIn(ExperimentalJewelApi::class)

package com.intellij.platform.ide.aiChatSessions

import coil3.PlatformContext
import com.intellij.diagnostic.rethrowControlFlowException
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.ui.icons.IconPathProvider
import org.jetbrains.jewel.bridge.icon.fromPlatformIcon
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
import org.jetbrains.jewel.ui.icon.IconKey
import org.jetbrains.jewel.ui.icon.IntelliJIconKey
import org.jetbrains.jewel.ui.icons.AllIconsKeys
import java.awt.datatransfer.StringSelection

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

  /** The maximum height of a thinking card body. Longer text scrolls inside the card. */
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

  /**
   * Returns the language name for a code-block toolbar.
   *
   * The fence info string can include extra tokens. This method uses the first token.
   */
  fun languageLabel(language: String): String {
    val token = languageToken(language)
    if (token.isEmpty()) return AiChatSessionsBundle.message("editor.code.language.unknown")
    return LANGUAGE_LABELS[token.lowercase()] ?: token
  }

  /**
   * Returns the icon for a code-block toolbar.
   *
   * Known aliases use Jewel file-type icons. Other tokens use the IDE file type when the
   * application is ready.
   */
  fun languageIconKey(language: String): IconKey {
    val token = languageToken(language).lowercase()
    LANGUAGE_ICON_KEYS[token]?.let { return it }
    val extension = LANGUAGE_EXTENSIONS[token] ?: token
    if (extension.isNotEmpty() && ApplicationManager.getApplication() != null) {
      try {
        val icon = FileTypeRegistry.getInstance().getFileTypeByExtension(extension).icon
        if (icon is IconPathProvider && !icon.originalPath.isNullOrEmpty()) {
          return IntelliJIconKey.fromPlatformIcon(icon)
        }
      }
      catch (e: Throwable) {
        rethrowControlFlowException(e)
      }
    }
    return AllIconsKeys.FileTypes.Text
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

internal fun languageToken(language: String): String {
  return language.substringBefore(' ').substringAfterLast('/').trim()
}

private val LANGUAGE_LABELS: Map<String, String> = hashMapOf(
  "bash" to "Shell",
  "c" to "C",
  "c++" to "C++",
  "cpp" to "C++",
  "cs" to "C#",
  "csharp" to "C#",
  "css" to "CSS",
  "go" to "Go",
  "html" to "HTML",
  "java" to "Java",
  "javascript" to "JavaScript",
  "js" to "JavaScript",
  "json" to "JSON",
  "kt" to "Kotlin",
  "kotlin" to "Kotlin",
  "md" to "Markdown",
  "markdown" to "Markdown",
  "py" to "Python",
  "python" to "Python",
  "rust" to "Rust",
  "sh" to "Shell",
  "shell" to "Shell",
  "sql" to "SQL",
  "ts" to "TypeScript",
  "typescript" to "TypeScript",
  "xml" to "XML",
  "yaml" to "YAML",
  "yml" to "YAML",
)

private val LANGUAGE_EXTENSIONS: Map<String, String> = hashMapOf(
  "bash" to "sh",
  "c++" to "cpp",
  "csharp" to "cs",
  "javascript" to "js",
  "kotlin" to "kt",
  "markdown" to "md",
  "python" to "py",
  "shell" to "sh",
  "typescript" to "ts",
  "yaml" to "yml",
)

private val LANGUAGE_ICON_KEYS: Map<String, IconKey> = hashMapOf(
  "bash" to AllIconsKeys.FileTypes.Text,
  "c" to AllIconsKeys.FileTypes.C,
  "c++" to AllIconsKeys.FileTypes.Cpp,
  "cpp" to AllIconsKeys.FileTypes.Cpp,
  "cs" to AllIconsKeys.FileTypes.Csharp,
  "csharp" to AllIconsKeys.FileTypes.Csharp,
  "css" to AllIconsKeys.FileTypes.Css,
  "go" to AllIconsKeys.Language.GO,
  "html" to AllIconsKeys.FileTypes.Html,
  "java" to AllIconsKeys.FileTypes.Java,
  "javascript" to AllIconsKeys.FileTypes.JavaScript,
  "js" to AllIconsKeys.FileTypes.JavaScript,
  "json" to AllIconsKeys.FileTypes.Json,
  "kt" to AllIconsKeys.Language.Kotlin,
  "kotlin" to AllIconsKeys.Language.Kotlin,
  "md" to AllIconsKeys.FileTypes.Markdown,
  "markdown" to AllIconsKeys.FileTypes.Markdown,
  "php" to AllIconsKeys.Language.Php,
  "py" to AllIconsKeys.Language.Python,
  "python" to AllIconsKeys.Language.Python,
  "ruby" to AllIconsKeys.Language.Ruby,
  "rust" to AllIconsKeys.Language.Rust,
  "scala" to AllIconsKeys.Language.Scala,
  "sh" to AllIconsKeys.FileTypes.Text,
  "shell" to AllIconsKeys.FileTypes.Text,
  "sql" to AllIconsKeys.FileTypes.Sql,
  "ts" to AllIconsKeys.FileTypes.TypeScript,
  "typescript" to AllIconsKeys.FileTypes.TypeScript,
  "xml" to AllIconsKeys.FileTypes.Xml,
  "yaml" to AllIconsKeys.FileTypes.Yaml,
  "yml" to AllIconsKeys.FileTypes.Yaml,
)
