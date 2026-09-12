// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.settings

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

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.messages.Topic
import org.jetbrains.annotations.Nls

/** The protocol that the assistant uses to talk to the model host. */
internal enum class AiAgentProtocol {
  OPENAI_COMPATIBLE,
  ANTHROPIC,
  AZURE_OPENAI,
  OLLAMA,
  ;

  val displayName: @Nls String
    get() = when (this) {
      OPENAI_COMPATIBLE -> AiChatSessionsBundle.message("settings.protocol.openai")
      ANTHROPIC -> AiChatSessionsBundle.message("settings.protocol.anthropic")
      AZURE_OPENAI -> AiChatSessionsBundle.message("settings.protocol.azure")
      OLLAMA -> AiChatSessionsBundle.message("settings.protocol.ollama")
    }
}

internal fun interface AiAgentSettingsListener {
  fun settingsChanged()
}

/**
 * Holds the assistant host settings of this IDE.
 *
 * The store writes the base URL, the protocol, and the model list to a local XML file.
 * The store writes the API key to [PasswordSafe].
 */
@Service(Service.Level.APP)
@State(
  name = "AiAgentSettings",
  storages = [Storage(value = "aiAgentSettings.xml", roamingType = RoamingType.DISABLED)],
)
internal class AiAgentSettings : SimplePersistentStateComponent<AiAgentSettings.State>(State()) {
  class State : BaseState() {
    var baseUrl: String? by string("")
    var redisUrl: String? by string("redis://127.0.0.1:6379/1")
    var redisUsername: String? by string("")
    var protocol: AiAgentProtocol by enum(AiAgentProtocol.OPENAI_COMPATIBLE)
    var models: MutableList<String> by list()
    var defaultPermission: AiChatPermission by enum(AiChatPermission.DEFAULT)
    var defaultModelId: String? by string("")
  }

  var baseUrl: String
    get() = state.baseUrl.orEmpty()
    set(value) {
      state.baseUrl = value.trim()
    }

  var redisUrl: String
    get() = state.redisUrl.orEmpty()
    set(value) {
      state.redisUrl = value.trim()
    }

  /** Stores the Redis password outside the settings XML. Access this property outside the EDT. */
  var redisPassword: String
    get() = PasswordSafe.instance.getPassword(redisCredentials()).orEmpty()
    set(value) {
      if (value.isEmpty()) PasswordSafe.instance.set(redisCredentials(), null)
      else PasswordSafe.instance.setPassword(redisCredentials(), value)
    }

  var protocol: AiAgentProtocol
    get() = state.protocol
    set(value) {
      state.protocol = value
    }

  var models: List<String>
    get() = state.models.toList()
    set(value) {
      state.models.clear()
      state.models.addAll(value.map { it.trim() }.filter { it.isNotEmpty() }.distinct())
    }

  /** The permission that a new session copies. */
  var defaultPermission: AiChatPermission
    get() = state.defaultPermission
    set(value) {
      state.defaultPermission = value
    }

  /** The model that a new session copies. An empty value uses the first model. */
  var defaultModelId: String
    get() = state.defaultModelId.orEmpty()
    set(value) {
      state.defaultModelId = value.trim()
    }

  /**
   * The API key in [PasswordSafe].
   *
   * Do not read or write this value on the EDT. The password store is a slow operation.
   */
  var apiKey: String
    get() = PasswordSafe.instance.getPassword(credentialAttributes()).orEmpty()
    set(value) {
      val key = value.trim()
      val attributes = credentialAttributes()
      if (key.isEmpty()) {
        PasswordSafe.instance.set(attributes, null)
      }
      else {
        PasswordSafe.instance.setPassword(attributes, key)
      }
    }

  /** Writes every field and tells every listener. */
  fun apply(baseUrl: String, protocol: AiAgentProtocol, models: List<String>, apiKey: String) {
    this.baseUrl = baseUrl
    this.protocol = protocol
    this.models = models
    persistApiKey(apiKey)
    ApplicationManager.getApplication().messageBus.syncPublisher(TOPIC).settingsChanged()
  }

  var redisUsername: String
    get() = state.redisUsername.orEmpty()
    set(value) {
      state.redisUsername = value.trim()
    }

  private fun persistApiKey(apiKey: String) {
    val write = { this.apiKey = apiKey }
    val application = ApplicationManager.getApplication()
    if (application.isUnitTestMode) {
      write()
    }
    else {
      application.executeOnPooledThread(write)
    }
  }

  companion object {
    @Topic.AppLevel
    val TOPIC: Topic<AiAgentSettingsListener> = Topic.create("AiAgentSettings", AiAgentSettingsListener::class.java)

    fun getInstance(): AiAgentSettings = service()

    private fun redisCredentials(): CredentialAttributes = CredentialAttributes(generateServiceName("AI Chat", "redis-password"))

    private fun credentialAttributes(): CredentialAttributes {
      return CredentialAttributes(generateServiceName("AI Chat", "agent-api-key"))
    }
  }
}
