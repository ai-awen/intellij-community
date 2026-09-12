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

import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.markdown.MarkdownBlock
import org.jetbrains.jewel.markdown.MarkdownMode
import org.jetbrains.jewel.markdown.extensions.MarkdownProcessorExtension
import org.jetbrains.jewel.markdown.extensions.autolink.AutolinkProcessorExtension
import org.jetbrains.jewel.markdown.extensions.github.alerts.GitHubAlertProcessorExtension
import org.jetbrains.jewel.markdown.extensions.github.strikethrough.GitHubStrikethroughProcessorExtension
import org.jetbrains.jewel.markdown.extensions.github.tables.GitHubTableProcessorExtension
import org.jetbrains.jewel.markdown.processing.MarkdownProcessor

internal object AiChatMarkdownProcessor {
  private val extensions: List<MarkdownProcessorExtension> = listOf(
    GitHubAlertProcessorExtension,
    GitHubTableProcessorExtension,
    GitHubStrikethroughProcessorExtension(),
    AutolinkProcessorExtension,
  )

  fun create(streaming: Boolean): MarkdownProcessor {
    return MarkdownProcessor(
      extensions = extensions,
      markdownMode = if (streaming) MarkdownMode.EditorPreview(null) else MarkdownMode.Standalone,
      parseEmbeddedHtml = true,
    )
  }

  fun parse(markdown: String): List<MarkdownBlock> {
    return create(streaming = false).processMarkdownDocument(markdown)
  }
}
