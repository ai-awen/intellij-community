// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.navigation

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

import com.intellij.openapi.util.io.FileUtil
import org.jetbrains.annotations.Nls
import org.jetbrains.annotations.NonNls

/**
 * One directory that owns a group of AI chat sessions.
 *
 * [path] is empty for sessions that do not match a known directory.
 * [displayName] is the folder name the tree shows.
 */
internal data class AiChatSessionDirectory(
  val path: @NonNls String,
  val displayName: @Nls String,
)

/**
 * One group in the session tree. [sessions] stay in the order of the input list.
 */
internal data class AiChatSessionGroup(
  val directory: AiChatSessionDirectory,
  val sessions: List<AiChatSession>,
)

/**
 * Groups sessions by the project directory and by every attached content root.
 *
 * A session belongs to the longest matching directory.
 * A session that matches no directory goes to the Other group.
 */
internal object AiChatSessionTree {
  fun groupSessions(
    directories: List<AiChatSessionDirectory>,
    sessions: List<AiChatSession>,
    otherDisplayName: @Nls String,
  ): List<AiChatSessionGroup> {
    val uniqueDirectories = uniqueDirectories(directories)
    val buckets = LinkedHashMap<String, MutableList<AiChatSession>>()
    for (directory in uniqueDirectories) {
      buckets[directory.path] = ArrayList()
    }
    val otherSessions = ArrayList<AiChatSession>()
    for (session in sessions) {
      val match = matchDirectory(uniqueDirectories, session.workingDirectory)
      if (match == null) {
        otherSessions.add(session)
      }
      else {
        buckets.getValue(match.path).add(session)
      }
    }
    val groups = ArrayList<AiChatSessionGroup>(uniqueDirectories.size + 1)
    for (directory in uniqueDirectories) {
      groups.add(AiChatSessionGroup(directory, buckets.getValue(directory.path)))
    }
    if (otherSessions.isNotEmpty()) {
      groups.add(AiChatSessionGroup(AiChatSessionDirectory(path = "", displayName = otherDisplayName), otherSessions))
    }
    return groups
  }

  /**
   * Returns the directory that owns [workingDirectory].
   *
   * The match uses the longest path.
   * A relative name matches the last segment of a directory.
   * An empty [workingDirectory] matches nothing.
   */
  fun matchDirectory(directories: List<AiChatSessionDirectory>, workingDirectory: String): AiChatSessionDirectory? {
    val sessionPath = normalizePath(workingDirectory)
    if (sessionPath.isEmpty()) return null
    val unique = uniqueDirectories(directories)
    var best: AiChatSessionDirectory? = null
    for (directory in unique) {
      if (!FileUtil.isAncestor(directory.path, sessionPath, false)) continue
      if (best == null || directory.path.length > best.path.length) {
        best = directory
      }
    }
    if (best != null) return best
    if (sessionPath.contains('/')) return null
    return unique.find { directory -> directory.displayName == sessionPath || lastSegment(directory.path) == sessionPath }
  }

  private fun lastSegment(path: String): String = path.substringAfterLast('/')

  /**
   * Returns the folder name of the directory that owns [workingDirectory].
   *
   * A matched directory uses [AiChatSessionDirectory.displayName].
   * An unmatched path uses the last segment.
   * An empty path has no folder name.
   */
  fun folderNameOf(directories: List<AiChatSessionDirectory>, workingDirectory: String): @Nls String? {
    val match = matchDirectory(directories, workingDirectory)
    if (match != null) return match.displayName
    if (workingDirectory.isEmpty()) return null
    return displayNameOf(workingDirectory)
  }

  fun displayNameOf(path: String): @Nls String {
    val normalized = normalizePath(path)
    if (normalized.isEmpty()) return path
    val name = normalized.substringAfterLast('/')
    @Suppress("HardCodedStringLiteral")
    return name.ifEmpty { normalized }
  }

  fun normalizePath(path: String): String {
    val trimmed = path.trim().trimEnd('/', '\\')
    if (trimmed.isEmpty()) return ""
    return FileUtil.toSystemIndependentName(trimmed)
  }

  private fun uniqueDirectories(directories: List<AiChatSessionDirectory>): List<AiChatSessionDirectory> {
    val unique = LinkedHashMap<String, AiChatSessionDirectory>()
    for (directory in directories) {
      val path = normalizePath(directory.path)
      if (path.isEmpty()) continue
      unique.putIfAbsent(path, directory.copy(path = path, displayName = directory.displayName.ifEmpty { displayNameOf(path) }))
    }
    return unique.values.toList()
  }
}
