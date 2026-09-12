// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions.agent.ui.session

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
import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.CommonShortcuts
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.CollectionComboBoxModel
import com.intellij.ui.InplaceButton
import com.intellij.ui.JBColor
import com.intellij.ui.RoundedLineBorder
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.ActionLink
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.panels.HorizontalLayout
import com.intellij.ui.components.panels.VerticalLayout
import com.intellij.util.Alarm
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.NamedColorUtil
import org.jetbrains.annotations.Nls
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Rectangle
import java.awt.event.ItemEvent
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Scrollable
import javax.swing.SwingConstants
import javax.swing.SwingUtilities

private val COMMAND_OUTPUT_MIN_HEIGHT: Int = JBUI.scale(32)
private val COMMAND_OUTPUT_MAX_HEIGHT: Int = JBUI.scale(120)

private val CARD_ARC: Int = JBUI.scale(8)
private val STREAM_RENDER_DELAY_MS: Long = 50
private val ADDED_LINES_COLOR: JBColor = JBColor.namedColor("Label.successForeground", 0x368F3E, 0x5FAD65)
private val REMOVED_LINES_COLOR: JBColor = JBColor.namedColor("Label.errorForeground", 0xC7222D, 0xF75464)

internal fun permissionText(permission: AiChatPermission): @Nls String = when (permission) {
  AiChatPermission.DEFAULT -> AiChatSessionsBundle.message("editor.permission.default")
  AiChatPermission.FULL_ACCESS -> AiChatSessionsBundle.message("editor.permission.full.access")
}

/**
 * Shows one AI chat session. The panel has the message stream and the input field.
 *
 * The panel keeps the messages itself. A later change moves them to [AiChatSessionService] and keeps this UI.
 */
internal class AiChatSessionPanel(
  private val project: Project,
  private val conversationId: String,
  initialMessages: List<AiChatMessage>,
  private val workingDirectory: String = "",
  initialPermission: AiChatPermission = AiChatPermission.DEFAULT,
  initialModelId: String = "",
  private val disposable: Disposable? = null,
  private val client: AiAgentAdkClient = AiAgentAdkClient(),
) {
  private val disposed = AtomicBoolean()
  private var request: Future<*>? = null
  private val messages: MutableList<AiChatMessage> = initialMessages.toMutableList()
  private var assistantDraftIndex: Int = -1
  private var busy: Boolean = false
  private var currentTaskId: String = ""
  private var pendingDraft: List<AiChatMessage>? = null
  private lateinit var sendButton: InplaceButton
  private var applyingConfig: Boolean = false
  private val markdownViews = HashMap<Int, AiChatMarkdownView>()
  private val thinkingCards = HashMap<Int, ThinkingCard>()
  private val streamRenderAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, disposable)

  private val stream = MessageStreamPanel()
  private lateinit var streamScroller: AiStreamScroller
  private val jumpToBottomButton = InplaceButton(
    AiChatSessionsBundle.message("editor.scroll.to.bottom.tooltip"),
    AllIcons.General.ArrowDown,
  ) { streamScroller.scrollToBottom() }.apply {
    accessibleContext.accessibleName = AiChatSessionsBundle.message("editor.scroll.to.bottom.accessible.name")
  }

  private val inputArea = JBTextArea().apply {
    lineWrap = true
    wrapStyleWord = true
    rows = 3
    isOpaque = false
    border = JBUI.Borders.empty(8, 10, 4, 10)
    emptyText.text = AiChatSessionsBundle.message("editor.input.empty.text")
    accessibleContext.accessibleName = AiChatSessionsBundle.message("editor.input.accessible.name")
  }

  // The two lists use the same ComboBox setup so the closed field and the popup share the same padding.
  private val permissionComboBox = createInputComboBox(
    items = AiChatPermission.entries.toTypedArray(),
    accessibleName = AiChatSessionsBundle.message("editor.permission.accessible.name"),
  ).apply {
    renderer = SimpleListCellRenderer.create { label, permission, _ ->
      label.text = permissionText(permission)
    }
  }

  private val modelComboBox = createInputComboBox(
    items = emptyArray<String>(),
    accessibleName = AiChatSessionsBundle.message("editor.model.accessible.name"),
  )

  val component: JComponent

  init {
    if (disposable != null) {
      Disposer.register(disposable, Disposable {
        disposed.set(true)
        request?.cancel(true)
        ApplicationManager.getApplication().executeOnPooledThread { client.close() }
      })
    }
    streamScroller = AiStreamScroller(
      content = stream,
      disposable = disposable,
      autoScroll = { true },
      jumpToBottomButton = jumpToBottomButton,
    )
    component = JPanel(BorderLayout()).apply {
      add(streamScroller.component, BorderLayout.CENTER)
      add(createInputPanel(), BorderLayout.SOUTH)
    }
    DumbAwareAction.create { send() }.registerCustomShortcutSet(CommonShortcuts.CTRL_ENTER, inputArea)
    fillModels(initialModelId)
    permissionComboBox.selectedItem = initialPermission
    rememberOpenedConfig(initialPermission, initialModelId)
    permissionComboBox.addItemListener { event ->
      if (event.stateChange == ItemEvent.SELECTED) {
        persistSessionConfig()
      }
    }
    modelComboBox.addItemListener { event ->
      if (event.stateChange == ItemEvent.SELECTED) {
        persistSessionConfig()
      }
    }
    if (disposable != null) {
      ApplicationManager.getApplication().messageBus.connect(disposable)
        .subscribe(AiAgentSettings.TOPIC, AiAgentSettingsListener { fillModels() })
    }
    render()
  }

  /** The input field takes the focus when the tab opens. */
  val preferredFocusedComponent: JComponent
    get() = inputArea

  private fun fillModels(preferredModelId: String? = null) {
    applyingConfig = true
    try {
      val selected = preferredModelId ?: (modelComboBox.selectedItem as? String)
      val defaultLabel = AiChatSessionsBundle.message("editor.model.default")
      val models = AiAgentSettings.getInstance().models
      val items = if (models.isEmpty()) listOf(defaultLabel) else models
      modelComboBox.model = CollectionComboBoxModel(items.toMutableList())
      val restored = selected?.takeIf { it.isNotEmpty() && items.contains(it) }
      modelComboBox.selectedItem = restored ?: items.first()
    }
    finally {
      applyingConfig = false
    }
  }

  private fun persistSessionConfig() {
    if (applyingConfig) {
      return
    }
    val permission = permissionComboBox.selectedItem as? AiChatPermission ?: AiChatPermission.DEFAULT
    AiChatSessionService.getInstance(project).updateSessionConfig(conversationId, permission, selectedModelId())
  }

  private fun rememberOpenedConfig(permission: AiChatPermission, modelId: String) {
    val resolved = modelId.ifEmpty { selectedModelId() }
    AiChatSessionService.getInstance(project).rememberDefaults(permission, resolved)
  }

  private fun persistMessages() {
    AiChatSessionService.getInstance(project).replaceMessages(conversationId, messages.toList())
  }

  private fun selectedModelId(): String {
    val defaultLabel = AiChatSessionsBundle.message("editor.model.default")
    return selectedModelId(modelComboBox.selectedItem as? String, AiAgentSettings.getInstance(), defaultLabel)
  }

  /** Puts the typed text in the stream, then asks the ADK host for the assistant answer. */
  private fun send() {
    if (AiChatSessionService.getInstance(project).isStreaming(conversationId)) {
      stop()
      return
    }
    val text = inputArea.text.trim()
    if (text.isEmpty() || busy) {
      return
    }
    messages.add(AiChatMessage.Text(AiChatAuthor.USER, text))
    persistMessages()
    inputArea.text = ""
    assistantDraftIndex = -1
    pendingDraft = null
    streamRenderAlarm.cancelAllRequests()
    streamScroller.scrollToBottom()
    requestAssistant()
  }

  private fun stop() {
    val taskId = currentTaskId
    if (taskId.isNotEmpty()) {
      client.cancelTask(taskId)
    }
    AiChatSessionService.getInstance(project).stopStreaming(conversationId)
  }

  private fun requestAssistant() {
    val settings = AiAgentSettings.getInstance()
    val model = selectedModelId()
    val modelBaseUrl = settings.baseUrl
    if (model.isEmpty() || modelBaseUrl.isEmpty()) {
      showAssistantError(AiChatSessionsBundle.message("editor.error.missing.settings"))
      return
    }
    busy = true
    val history = historyMessages(messages)
    val conversation = conversationId
    val workspace = AiChatFileLocator.resolveWorkingDirectory(workingDirectory, project.basePath)
    val toolAccessMode = AiAgentAdkProtocol.toolAccessModeOf(
      permissionComboBox.selectedItem as? AiChatPermission ?: AiChatPermission.DEFAULT,
    )
    request = ApplicationManager.getApplication().executeOnPooledThread {
      try {
        val apiKey = settings.apiKey
        if (apiKey.isEmpty()) {
          invokeLater { showAssistantError(AiChatSessionsBundle.message("editor.error.missing.settings")) }
          return@executeOnPooledThread
        }
        val taskId = client.createTask(
          conversationId = conversation,
          model = model,
          apiKey = apiKey,
          modelBaseUrl = modelBaseUrl,
          messages = history,
          workingDirectory = workspace,
          toolAccessMode = toolAccessMode,
        )
        invokeLater { currentTaskId = taskId }
        val content = AiChatStreamContent()
        client.pullUntilFinish(taskId) { event ->
          when (event.kind) {
            AiAgentStreamEvent.Kind.MARKDOWN,
            AiAgentStreamEvent.Kind.ERROR,
            AiAgentStreamEvent.Kind.THINKING,
            AiAgentStreamEvent.Kind.THINKING_LOADING,
            AiAgentStreamEvent.Kind.TOOL_CALL,
            AiAgentStreamEvent.Kind.TOOL_RESULT,
            AiAgentStreamEvent.Kind.TOOL_APPROVAL,
              -> {
              content.apply(event)
              val snapshot = content.messages()
              invokeLater { scheduleAssistantDraft(snapshot) }
            }
            else -> Unit
          }
        }
        content.finish()
        val snapshot = content.messages()
        invokeLater { scheduleAssistantDraft(snapshot) }
      }
      catch (error: Throwable) {
        rethrowControlFlowException(error)
        invokeLater {
          showAssistantError(error.message ?: AiChatSessionsBundle.message("editor.error.request.failed"))
        }
      }
      finally {
        invokeLater {
          flushAssistantDraft()
          persistMessages()
          AiChatSessionService.getInstance(project).finishStreaming(conversationId)
          currentTaskId = ""
          busy = false
          updateSendButton()
        }
      }
    }
    AiChatSessionService.getInstance(project).startStreaming(conversationId, request!!)
    updateSendButton()
  }

  private fun invokeLater(block: () -> Unit) {
    ApplicationManager.getApplication().invokeLater {
      if (!disposed.get() && !project.isDisposed) block()
    }
  }

  private fun scheduleAssistantDraft(draft: List<AiChatMessage>) {
    pendingDraft = draft
    if (!streamRenderAlarm.isEmpty) {
      return
    }
    streamRenderAlarm.addRequest({ flushAssistantDraft() }, STREAM_RENDER_DELAY_MS)
  }

  private fun flushAssistantDraft() {
    val draft = pendingDraft ?: return
    pendingDraft = null
    streamRenderAlarm.cancelAllRequests()
    setAssistantDraft(draft)
  }

  private fun setAssistantDraft(draft: List<AiChatMessage>) {
    if (assistantDraftIndex >= 0) {
      while (messages.size > assistantDraftIndex) {
        messages.removeAt(messages.lastIndex)
      }
    }
    if (draft.isEmpty()) {
      assistantDraftIndex = -1
      render()
      return
    }
    assistantDraftIndex = messages.size
    messages.addAll(draft)
    render()
  }

  private fun showAssistantError(text: String) {
    setAssistantDraft(listOf(AiChatMessage.Text(AiChatAuthor.ASSISTANT, text)))
  }

  private fun render() {
    if (tryUpdateLiveCards()) {
      streamScroller.requestContentSyncAfterLayout()
      return
    }
    stream.removeAll()
    val live = HashSet<Int>()
    for ((index, message) in messages.withIndex()) {
      stream.add(createCard(message, index, live))
    }
    markdownViews.keys.retainAll(live)
    thinkingCards.keys.retainAll(live)
    stream.revalidate()
    stream.repaint()
    streamScroller.requestContentSyncAfterLayout()
  }

  private fun updateSendButton() {
    if (!::sendButton.isInitialized) return
    val streaming = AiChatSessionService.getInstance(project).isStreaming(conversationId)
    sendButton.icon = if (streaming) AllIcons.Actions.Suspend else AllIcons.Actions.Execute
    sendButton.toolTipText = AiChatSessionsBundle.message(if (streaming) "editor.stop.tooltip" else "editor.send.tooltip")
    sendButton.accessibleContext.accessibleName = sendButton.toolTipText
  }

  private fun tryUpdateLiveCards(): Boolean {
    if (stream.componentCount != messages.size) {
      return false
    }
    for ((index, message) in messages.withIndex()) {
      when (message) {
        is AiChatMessage.Text -> {
          if (index < assistantDraftIndex) continue
          val view = markdownViews[index] ?: return false
          view.setMarkdown(message.text)
        }
        is AiChatMessage.Thinking -> {
          if (index < assistantDraftIndex) continue
          val card = thinkingCards[index] ?: return false
          card.update(message)
        }
        else -> return false
      }
    }
    return true
  }

  private fun createInputPanel(): JComponent {
    sendButton = InplaceButton(AiChatSessionsBundle.message("editor.send.tooltip"), AllIcons.Actions.Execute) { send() }
    val leftGroup = JPanel(HorizontalLayout(JBUI.scale(6), SwingConstants.CENTER)).apply {
      isOpaque = false
      add(permissionComboBox)
      add(modelComboBox)
    }
    val bottomRow = JPanel(BorderLayout()).apply {
      isOpaque = false
      border = JBUI.Borders.empty(0, 8, 6, 8)
      add(leftGroup, BorderLayout.WEST)
      add(sendButton, BorderLayout.EAST)
    }
    val box = JPanel(BorderLayout()).apply {
      isOpaque = false
      border = RoundedLineBorder(JBColor.border(), CARD_ARC)
      add(inputArea, BorderLayout.CENTER)
      add(bottomRow, BorderLayout.SOUTH)
    }
    return JPanel(BorderLayout()).apply {
      border = JBUI.Borders.empty(8, 12, 12, 12)
      add(box, BorderLayout.CENTER)
    }
  }

  private fun createCard(message: AiChatMessage, index: Int, live: MutableSet<Int>): JComponent = when (message) {
    is AiChatMessage.Text -> createTextCard(message, index, live)
    is AiChatMessage.Thinking -> createThinkingCard(message, index, live)
    is AiChatMessage.FileChange -> createFileChangeCard(message)
    is AiChatMessage.Command -> createCommandCard(message)
    is AiChatMessage.Tool -> createToolCard(message)
  }

  private fun createThinkingCard(message: AiChatMessage.Thinking, index: Int, live: MutableSet<Int>): JComponent {
    live.add(index)
    val card = thinkingCards.getOrPut(index) {
      ThinkingCard(project, message, disposable).also { created ->
        created.onHeightChanged { streamScroller.requestContentSyncAfterLayout() }
      }
    }
    card.update(message)
    return card.component
  }

  /** The text of the assistant fills the width of the stream. The text of the user comes in a card. */
  private fun createTextCard(message: AiChatMessage.Text, index: Int, live: MutableSet<Int>): JComponent {
    live.add(index)
    val view = markdownViews.getOrPut(index) {
      AiChatMarkdownView(
        project = project,
        initialText = message.text,
        streaming = assistantDraftIndex >= 0 && index >= assistantDraftIndex,
      ).also { created ->
        created.onHeightChanged { streamScroller.requestContentSyncAfterLayout() }
      }
    }
    view.setMarkdown(message.text)
    return wrapTextCard(message.author, view.component)
  }

  private fun wrapTextCard(author: AiChatAuthor, markdown: JComponent): JComponent {
    return if (author == AiChatAuthor.ASSISTANT) {
      markdown
    }
    else {
      JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.compound(RoundedLineBorder(JBColor.border(), CARD_ARC), JBUI.Borders.empty(6, 10))
        add(markdown, BorderLayout.CENTER)
      }
    }
  }

  private fun createFileChangeCard(message: AiChatMessage.FileChange): JComponent {
    val kindLabel = when (message.kind) {
      AiChatFileChangeKind.CREATED ->
        JBLabel(AiChatSessionsBundle.message("editor.file.created"), AllIcons.Actions.AddFile, SwingConstants.LEFT)
      AiChatFileChangeKind.EDITED ->
        JBLabel(AiChatSessionsBundle.message("editor.file.edited"), AllIcons.Actions.Edit, SwingConstants.LEFT)
      AiChatFileChangeKind.DELETED ->
        JBLabel(AiChatSessionsBundle.message("editor.file.deleted"), AllIcons.Actions.GC, SwingConstants.LEFT)
      AiChatFileChangeKind.READ ->
        JBLabel(AiChatSessionsBundle.message("editor.file.read"), AllIcons.FileTypes.Any_type, SwingConstants.LEFT)
    }
    kindLabel.foreground = NamedColorUtil.getInactiveTextColor()
    val fileName = fileNameOf(message.path)
    val heading = JPanel(HorizontalLayout(JBUI.scale(6), SwingConstants.CENTER)).apply {
      isOpaque = false
      add(kindLabel)
      add(JBLabel(fileName).apply {
        toolTipText = message.path
      })
      add(createFilePathLink(message.path, message.kind != AiChatFileChangeKind.DELETED))
      if (message.kind != AiChatFileChangeKind.READ) {
        add(createLinesLabel(AiChatSessionsBundle.message("editor.lines.added", message.addedLines), ADDED_LINES_COLOR))
        add(createLinesLabel(AiChatSessionsBundle.message("editor.lines.removed", message.removedLines), REMOVED_LINES_COLOR))
      }
      if (message.approvalStatus == AiChatApprovalStatus.PENDING) {
        add(createApprovalLink(message.approvalId, confirmed = true))
        add(createApprovalLink(message.approvalId, confirmed = false))
      }
    }
    return AiChatCollapsibleCard(
      header = heading,
      body = null,
      expandAccessibleName = AiChatSessionsBundle.message("editor.tool.expand", message.path),
      collapseAccessibleName = AiChatSessionsBundle.message("editor.tool.collapse", message.path),
    ).component
  }

  private fun createApprovalLink(approvalId: String, confirmed: Boolean): ActionLink {
    val text = if (confirmed) {
      AiChatSessionsBundle.message("editor.tool.approve")
    }
    else {
      AiChatSessionsBundle.message("editor.tool.reject")
    }
    return ActionLink(text) {
      confirmTool(approvalId, confirmed)
    }.apply {
      accessibleContext.accessibleName = if (confirmed) {
        AiChatSessionsBundle.message("editor.tool.approve.accessible.name")
      }
      else {
        AiChatSessionsBundle.message("editor.tool.reject.accessible.name")
      }
    }
  }

  private fun confirmTool(approvalId: String, confirmed: Boolean) {
    val taskId = currentTaskId
    if (taskId.isEmpty() || approvalId.isEmpty()) {
      return
    }
    ApplicationManager.getApplication().executeOnPooledThread {
      try {
        client.confirmTool(taskId, approvalId, confirmed)
      }
      catch (error: Throwable) {
        rethrowControlFlowException(error)
        invokeLater {
          showAssistantError(error.message ?: AiChatSessionsBundle.message("editor.error.request.failed"))
        }
      }
    }
  }

  /**
   * A command row. The header shows the command line.
   * The body is a compact, read-only view of the output, not a live Terminal tool-window session.
   */
  private fun createCommandCard(message: AiChatMessage.Command): JComponent {
    val heading = JPanel(HorizontalLayout(JBUI.scale(6), SwingConstants.CENTER)).apply {
      isOpaque = false
      add(JBLabel(AllIcons.Nodes.Console))
      add(JBLabel(message.commandLine).apply {
        font = JBUI.Fonts.create(Font.MONOSPACED, JBFont.small().size)
        foreground = NamedColorUtil.getInactiveTextColor()
        toolTipText = message.commandLine
      })
      add(JBLabel(statusText(message.status)).apply { font = JBFont.small() })
      if (message.approvalStatus == AiChatApprovalStatus.PENDING) {
        add(createApprovalLink(message.approvalId, confirmed = true))
        add(createApprovalLink(message.approvalId, confirmed = false))
      }
    }
    val body = if (message.output.isNotEmpty()) createCommandOutput(message.output) else null
    return AiChatCollapsibleCard(
      header = heading,
      body = body,
      expandAccessibleName = AiChatSessionsBundle.message("editor.tool.expand", message.commandLine),
      collapseAccessibleName = AiChatSessionsBundle.message("editor.tool.collapse", message.commandLine),
    ).component
  }

  private fun createToolCard(message: AiChatMessage.Tool): JComponent {
    val heading = JPanel(HorizontalLayout(JBUI.scale(6), SwingConstants.CENTER)).apply {
      isOpaque = false
      add(JBLabel(AllIcons.Nodes.Plugin))
      add(JBLabel(message.name).apply { foreground = NamedColorUtil.getInactiveTextColor() })
      add(JBLabel(statusText(message.status)).apply { font = JBFont.small() })
    }
    val body = if (message.detail.isNotEmpty()) createOutputArea(message.detail) else null
    return AiChatCollapsibleCard(
      header = heading,
      body = body,
      expandAccessibleName = AiChatSessionsBundle.message("editor.tool.expand", message.name),
      collapseAccessibleName = AiChatSessionsBundle.message("editor.tool.collapse", message.name),
    ).component
  }

  private fun statusText(status: AiChatToolStatus): @Nls String = when (status) {
    AiChatToolStatus.RUNNING -> AiChatSessionsBundle.message("editor.tool.status.running")
    AiChatToolStatus.COMPLETED -> AiChatSessionsBundle.message("editor.tool.status.completed")
    AiChatToolStatus.FAILED -> AiChatSessionsBundle.message("editor.tool.status.failed")
  }

  /**
   * A compact, read-only view of the command output. The height stays between 32 px and 120 px.
   * The nested scroller keeps a wheel move inside this row so the outer stream does not lock.
   */
  private fun createCommandOutput(output: String): JComponent {
    val area = createOutputArea(output)
    val nested = AiStreamScroller(
      content = area,
      disposable = disposable,
      autoScroll = { false },
      containOverscroll = true,
    )
    return object : JPanel(BorderLayout()) {
      init {
        isOpaque = false
        add(nested.component, BorderLayout.CENTER)
      }

      override fun getPreferredSize(): Dimension {
        val contentHeight = area.preferredSize.height
        val height = contentHeight.coerceIn(COMMAND_OUTPUT_MIN_HEIGHT, COMMAND_OUTPUT_MAX_HEIGHT)
        return Dimension(super.getPreferredSize().width, height)
      }
    }
  }

  private fun createOutputArea(text: String): JBTextArea = JBTextArea(text).apply {
    isEditable = false
    isOpaque = false
    lineWrap = true
    wrapStyleWord = true
    border = JBUI.Borders.empty(4, 10, 8, 10)
    font = JBUI.Fonts.create(Font.MONOSPACED, JBFont.small().size)
  }

  private fun createFilePathLink(path: String, locatable: Boolean): JComponent {
    if (!locatable) {
      return JBLabel(path).apply { toolTipText = path }
    }
    return ActionLink(path) {
      AiChatFileLocator.locate(project, workingDirectory, path)
    }.apply {
      toolTipText = path
      accessibleContext.accessibleName = AiChatSessionsBundle.message("editor.file.locate.accessible.name", path)
    }
  }

  private fun createLinesLabel(text: @Nls String, color: Color): JBLabel = JBLabel(text).apply {
    font = JBFont.small()
    foreground = color
  }

}

internal fun fileNameOf(path: String): String {
  val normalized = AiChatSessionTree.normalizePath(path)
  if (normalized.isEmpty()) return path
  return normalized.substringAfterLast('/').ifEmpty { normalized }
}

private class ThinkingCard(
  project: Project,
  initial: AiChatMessage.Thinking,
  disposable: Disposable?,
) {
  private var streaming: Boolean = initial.streaming
  private var heightCallback: ((Int) -> Unit)? = null
  private val title = JBLabel(thinkingTitle(initial.streaming), AllIcons.Actions.IntentionBulb, SwingConstants.LEFT).apply {
    foreground = NamedColorUtil.getInactiveTextColor()
  }
  private val markdown = AiChatMarkdownView(project, initial.text, streaming = initial.streaming)
  private val nestedScroller = AiStreamScroller(
    content = markdown.component,
    disposable = disposable,
    autoScroll = { streaming },
    containOverscroll = true,
  )
  private val body = object : JPanel(BorderLayout()) {
    init {
      isOpaque = false
      border = JBUI.Borders.empty(4, 10, 8, 10)
      add(nestedScroller.component, BorderLayout.CENTER)
    }

    override fun getPreferredSize(): Dimension {
      val contentHeight = markdown.component.preferredSize.height
      val height = if (contentHeight <= 0) {
        JBUI.scale(16)
      }
      else {
        contentHeight.coerceIn(JBUI.scale(16), maxThinkingBodyHeight())
      }
      val insets = insets
      return Dimension(
        super.getPreferredSize().width.coerceAtLeast(JBUI.scale(120)),
        height + insets.top + insets.bottom,
      )
    }

    override fun getMinimumSize(): Dimension = Dimension(0, JBUI.scale(16))

    private fun maxThinkingBodyHeight(): Int {
      val window = SwingUtilities.getWindowAncestor(this)
      if (window != null && window.height > 0) {
        return (window.height / 3).coerceAtLeast(JBUI.scale(16))
      }
      return JBUI.scale(AiChatMarkdown.maxThinkingBodyHeight())
    }
  }
  private val card = AiChatCollapsibleCard(
    header = title,
    body = body,
    expandAccessibleName = AiChatSessionsBundle.message("editor.thinking.expand"),
    collapseAccessibleName = AiChatSessionsBundle.message("editor.thinking.collapse"),
    initiallyOpen = initial.streaming || initial.text.isNotEmpty(),
  )

  val component: JComponent = card.component

  init {
    markdown.onHeightChanged {
      body.revalidate()
      nestedScroller.requestContentSyncAfterLayout()
      heightCallback?.invoke(it)
    }
  }

  fun onHeightChanged(callback: (Int) -> Unit) {
    heightCallback = callback
  }

  fun update(message: AiChatMessage.Thinking) {
    streaming = message.streaming
    title.text = thinkingTitle(message.streaming)
    markdown.setMarkdown(message.text)
    body.invalidate()
    body.revalidate()
    nestedScroller.requestContentSyncAfterLayout()
  }
}

private fun thinkingTitle(streaming: Boolean): @Nls String {
  return if (streaming) {
    AiChatSessionsBundle.message("editor.thinking.running")
  }
  else {
    AiChatSessionsBundle.message("editor.thinking.completed")
  }
}

/**
 * The column of the message cards.
 *
 * The panel implements [Scrollable] to take the width of the viewport. A card needs a known width to wrap the text.
 */
private class MessageStreamPanel : JPanel(VerticalLayout(JBUI.scale(10))), Scrollable {
  init {
    border = JBUI.Borders.empty(12)
  }

  override fun getPreferredScrollableViewportSize(): Dimension = preferredSize

  override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int = JBUI.scale(16)

  override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int = visibleRect.height

  override fun getScrollableTracksViewportWidth(): Boolean = true

  override fun getScrollableTracksViewportHeight(): Boolean = false
}

/**
 * A closed list for the input row. Both lists use this factory so they share the same padding and have no icon.
 */
private fun <T> createInputComboBox(items: Array<T>, accessibleName: @Nls String): ComboBox<T> {
  return ComboBox(items).apply {
    font = JBFont.small()
    accessibleContext.accessibleName = accessibleName
  }
}
