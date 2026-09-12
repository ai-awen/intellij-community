// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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

import com.intellij.diagnostic.rethrowControlFlowException
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.ui.icons.IconPathProvider
import org.jetbrains.jewel.bridge.icon.fromPlatformIcon
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.ui.icon.IconKey
import org.jetbrains.jewel.ui.icon.IntelliJIconKey
import org.jetbrains.jewel.ui.icons.AllIconsKeys

@OptIn(ExperimentalJewelApi::class)
internal object AiChatCodeLanguage {
  fun label(language: String): String {
    val token = token(language)
    if (token.isEmpty()) return AiChatSessionsBundle.message("editor.code.language.unknown")
    return LANGUAGE_LABELS[token.lowercase()] ?: token
  }

  fun iconKey(language: String): IconKey {
    val token = token(language).lowercase()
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

  private fun token(language: String): String {
    return language.substringBefore(' ').substringAfterLast('/').trim()
  }
}

private val LANGUAGE_LABELS: Map<String, String> = hashMapOf(
  "bash" to "Shell", "c" to "C", "c++" to "C++", "cpp" to "C++",
  "cs" to "C#", "csharp" to "C#", "css" to "CSS", "go" to "Go",
  "html" to "HTML", "java" to "Java", "javascript" to "JavaScript",
  "js" to "JavaScript", "json" to "JSON", "kt" to "Kotlin",
  "kotlin" to "Kotlin", "md" to "Markdown", "markdown" to "Markdown",
  "py" to "Python", "python" to "Python", "rust" to "Rust",
  "sh" to "Shell", "shell" to "Shell", "sql" to "SQL",
  "ts" to "TypeScript", "typescript" to "TypeScript", "xml" to "XML",
  "yaml" to "YAML", "yml" to "YAML",
)

private val LANGUAGE_EXTENSIONS: Map<String, String> = hashMapOf(
  "bash" to "sh", "c++" to "cpp", "csharp" to "cs",
  "javascript" to "js", "kotlin" to "kt", "markdown" to "md",
  "python" to "py", "shell" to "sh", "typescript" to "ts", "yaml" to "yml",
)

private val LANGUAGE_ICON_KEYS: Map<String, IconKey> = hashMapOf(
  "bash" to AllIconsKeys.FileTypes.Text, "c" to AllIconsKeys.FileTypes.C,
  "c++" to AllIconsKeys.FileTypes.Cpp, "cpp" to AllIconsKeys.FileTypes.Cpp,
  "cs" to AllIconsKeys.FileTypes.Csharp, "csharp" to AllIconsKeys.FileTypes.Csharp,
  "css" to AllIconsKeys.FileTypes.Css, "go" to AllIconsKeys.Language.GO,
  "html" to AllIconsKeys.FileTypes.Html, "java" to AllIconsKeys.FileTypes.Java,
  "javascript" to AllIconsKeys.FileTypes.JavaScript, "js" to AllIconsKeys.FileTypes.JavaScript,
  "json" to AllIconsKeys.FileTypes.Json, "kt" to AllIconsKeys.Language.Kotlin,
  "kotlin" to AllIconsKeys.Language.Kotlin, "md" to AllIconsKeys.FileTypes.Markdown,
  "markdown" to AllIconsKeys.FileTypes.Markdown, "php" to AllIconsKeys.Language.Php,
  "py" to AllIconsKeys.Language.Python, "python" to AllIconsKeys.Language.Python,
  "ruby" to AllIconsKeys.Language.Ruby, "rust" to AllIconsKeys.Language.Rust,
  "scala" to AllIconsKeys.Language.Scala, "sh" to AllIconsKeys.FileTypes.Text,
  "shell" to AllIconsKeys.FileTypes.Text, "sql" to AllIconsKeys.FileTypes.Sql,
  "ts" to AllIconsKeys.FileTypes.TypeScript, "typescript" to AllIconsKeys.FileTypes.TypeScript,
  "xml" to AllIconsKeys.FileTypes.Xml, "yaml" to AllIconsKeys.FileTypes.Yaml,
  "yml" to AllIconsKeys.FileTypes.Yaml,
)
