// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.ui.settings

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

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.Messages
import com.intellij.ui.CollectionListModel
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBList
import com.intellij.ui.dsl.builder.Align
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.COLUMNS_LARGE
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.toNullableProperty
import com.intellij.ui.dsl.listCellRenderer.textListCellRenderer
import javax.swing.JComponent
import javax.swing.ListSelectionModel

/**
 * The form of the agent settings. The form writes the values on [apply].
 */
internal class AiAgentSettingsPanel(private val project: Project) {
  private val form = FormState()
  private val modelsModel = CollectionListModel<String>()
  private val modelsList = JBList(modelsModel).apply {
    selectionMode = ListSelectionModel.SINGLE_SELECTION
    emptyText.setText(AiChatSessionsBundle.message("settings.models.empty"))
    accessibleContext.accessibleName = AiChatSessionsBundle.message("settings.models.accessible.name")
  }

  val component: DialogPanel = panel {
    row(AiChatSessionsBundle.message("settings.base.url")) {
      textField()
        .bindText(form::baseUrl)
        .columns(COLUMNS_LARGE)
        .align(AlignX.FILL)
        .resizableColumn()
    }
    row(AiChatSessionsBundle.message("settings.api.key")) {
      passwordField()
        .bindText(form::apiKey)
        .columns(COLUMNS_LARGE)
        .align(AlignX.FILL)
        .resizableColumn()
    }
    row(AiChatSessionsBundle.message("settings.protocol")) {
      comboBox(AiAgentProtocol.entries, textListCellRenderer { it?.displayName })
        .bindItem(form::protocol.toNullableProperty(AiAgentProtocol.OPENAI_COMPATIBLE))
    }
    group(AiChatSessionsBundle.message("settings.redis.group")) {
      row(AiChatSessionsBundle.message("settings.redis.url")) {
        textField().bindText(form::redisUrl).columns(COLUMNS_LARGE).align(AlignX.FILL).resizableColumn()
          .validationOnApply {
            if (validRedisUrl(it.text)) null else error(AiChatSessionsBundle.message("settings.redis.url.invalid"))
          }
      }
      row(AiChatSessionsBundle.message("settings.redis.password")) {
        passwordField().bindText(form::redisPassword).columns(COLUMNS_LARGE).align(AlignX.FILL).resizableColumn()
      }
      row(AiChatSessionsBundle.message("settings.redis.username")) {
        textField().bindText(form::redisUsername).columns(COLUMNS_LARGE).align(AlignX.FILL).resizableColumn()
      }
    }
    group(AiChatSessionsBundle.message("settings.models.group")) {
      row {
        cell(createModelsList()).align(Align.FILL)
      }.resizableRow()
    }
    row {
      button(AiChatSessionsBundle.message("settings.save")) {
        save()
      }
    }
    onIsModified { modelsModel.items != AiAgentSettings.getInstance().models }
    onReset { resetModels() }
    onApply { persist() }
  }

  val preferredFocusedComponent: JComponent
    get() = component

  fun isModified(): Boolean = component.isModified()

  fun reset() {
    val settings = AiAgentSettings.getInstance()
    val baseUrl = settings.baseUrl
    val protocol = settings.protocol
    val models = settings.models
    val application = ApplicationManager.getApplication()
    val redisUrl = settings.redisUrl
    val redisUsername = settings.redisUsername
    val fill = { apiKey: String, redisPassword: String ->
      form.redisUrl = redisUrl
      form.redisUsername = redisUsername
      form.redisPassword = redisPassword
      form.baseUrl = baseUrl
      form.apiKey = apiKey
      form.protocol = protocol
      modelsModel.removeAll()
      modelsModel.add(models)
      component.reset()
    }
    if (application.isUnitTestMode) {
      fill(settings.apiKey, settings.redisPassword)
      return
    }
    application.executeOnPooledThread {
      val apiKey = settings.apiKey
      val redisPassword = settings.redisPassword
      application.invokeLater { fill(apiKey, redisPassword) }
    }
  }

  private fun save() {
    if (component.validateAll().isNotEmpty()) {
      return
    }
    component.apply()
  }

  private fun persist() {
    val settings = AiAgentSettings.getInstance()
    settings.redisUrl = form.redisUrl
    settings.redisUsername = form.redisUsername
    val password = form.redisPassword
    val application = ApplicationManager.getApplication()
    if (application.isUnitTestMode) settings.redisPassword = password
    else application.executeOnPooledThread { settings.redisPassword = password }
    AiAgentSettings.getInstance().apply(
      baseUrl = form.baseUrl,
      protocol = form.protocol,
      models = modelsModel.items,
      apiKey = form.apiKey,
    )
  }

  private fun resetModels() {
    modelsModel.removeAll()
    modelsModel.add(AiAgentSettings.getInstance().models)
  }

  private fun createModelsList(): JComponent {
    return ToolbarDecorator.createDecorator(modelsList)
      .setAddAction { addModel() }
      .setRemoveAction { removeSelectedModel() }
      .createPanel()
  }

  private fun addModel() {
    val name = Messages.showInputDialog(
      project,
      AiChatSessionsBundle.message("settings.models.add.prompt"),
      AiChatSessionsBundle.message("settings.models.add.title"),
      null,
    )?.trim().orEmpty()
    if (name.isEmpty() || modelsModel.items.contains(name)) {
      return
    }
    modelsModel.add(name)
    modelsList.selectedIndex = modelsModel.size - 1
  }

  private fun removeSelectedModel() {
    val index = modelsList.selectedIndex
    if (index < 0) {
      return
    }
    modelsModel.remove(index)
  }

  private class FormState {
    var redisUrl: String = ""
    var redisUsername: String = ""
    var redisPassword: String = ""
    var baseUrl: String = ""
    var apiKey: String = ""
    var protocol: AiAgentProtocol = AiAgentProtocol.OPENAI_COMPATIBLE
  }
}

internal fun validRedisUrl(value: String): Boolean {
  val uri = try {
    java.net.URI(value.trim())
  }
  catch (_: java.net.URISyntaxException) {
    return false
  }
  return uri.scheme in setOf("redis", "rediss") && !uri.host.isNullOrEmpty() &&
         uri.port in -1..65535 && uri.port != 0 && uri.rawUserInfo?.contains(':') != true &&
         uri.rawQuery == null && uri.rawFragment == null &&
         (uri.path.isNullOrEmpty() || uri.path == "/" || uri.path.removePrefix("/").toIntOrNull()?.let { it >= 0 } == true)
}
