// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.persistence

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

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.util.xmlb.annotations.Attribute
import com.intellij.util.xmlb.annotations.Tag
import com.intellij.util.xmlb.annotations.XCollection

/**
 * Holds the session list of the project in the IDE cache file.
 *
 * The store does not hold message bodies. Message bodies live in [AiChatSessionBodyStore].
 */
@Service(Service.Level.PROJECT)
@State(
  name = "AiChatSessionStore",
  storages = [Storage(value = StoragePathMacros.CACHE_FILE, roamingType = RoamingType.DISABLED)],
  allowLoadInTests = true,
)
internal class AiChatSessionStore : SimplePersistentStateComponent<AiChatSessionStore.State>(State()) {
  class State : BaseState() {
    @get:Attribute
    var activeSessionId: String? by string()

    @get:XCollection(propertyElementName = "sessions")
    var sessions: MutableList<Record> by list()
  }

  @Tag("session")
  class Record : BaseState() {
    @get:Attribute
    var id: String? by string()

    @get:Attribute
    var title: String? by string()

    @get:Attribute
    var updatedAtMillis: Long by property(0L)

    @get:Attribute
    var workingDirectory: String? by string()

    @get:Attribute
    var permission: AiChatPermission by enum(AiChatPermission.DEFAULT)

    @get:Attribute
    var modelId: String? by string()
  }

  fun records(): List<Record> = state.sessions.toList()

  fun activeSessionId(): String? = state.activeSessionId

  fun setActiveSessionId(id: String?) {
    state.activeSessionId = id
  }

  fun replaceAll(sessions: List<AiChatSession>) {
    state.sessions.clear()
    for (session in sessions) {
      state.sessions.add(recordOf(session))
    }
  }

  fun clear() {
    state.sessions.clear()
  }

  companion object {
    fun getInstance(project: Project): AiChatSessionStore = project.service()

    internal fun recordOf(session: AiChatSession): Record {
      val record = Record()
      record.id = session.id
      record.title = session.title
      record.updatedAtMillis = session.updatedAtMillis
      record.workingDirectory = session.workingDirectory
      record.permission = session.permission
      record.modelId = session.modelId
      return record
    }
  }
}
