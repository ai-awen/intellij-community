// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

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
    val fill = { apiKey: String ->
      form.baseUrl = baseUrl
      form.apiKey = apiKey
      form.protocol = protocol
      modelsModel.removeAll()
      modelsModel.add(models)
      component.reset()
    }
    if (application.isUnitTestMode) {
      fill(settings.apiKey)
      return
    }
    application.executeOnPooledThread {
      val apiKey = settings.apiKey
      application.invokeLater { fill(apiKey) }
    }
  }

  private fun save() {
    if (component.validateAll().isNotEmpty()) {
      return
    }
    component.apply()
  }

  private fun persist() {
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
    var baseUrl: String = ""
    var apiKey: String = ""
    var protocol: AiAgentProtocol = AiAgentProtocol.OPENAI_COMPATIBLE
  }
}
