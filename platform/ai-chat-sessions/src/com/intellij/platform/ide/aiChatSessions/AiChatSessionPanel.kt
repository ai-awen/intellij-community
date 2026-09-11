// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.platform.ide.aiChatSessions

import com.intellij.diagnostic.rethrowControlFlowException
import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.CommonShortcuts
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.CollectionComboBoxModel
import com.intellij.ui.InplaceButton
import com.intellij.ui.JBColor
import com.intellij.ui.RoundedLineBorder
import com.intellij.ui.SimpleListCellRenderer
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
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Scrollable
import javax.swing.SwingConstants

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
  initialPermission: AiChatPermission = AiChatPermission.DEFAULT,
  initialModelId: String = "",
  private val disposable: Disposable? = null,
  private val client: AiAgentAdkClient = AiAgentAdkClient(),
) {
  private val messages: MutableList<AiChatMessage> = initialMessages.toMutableList()
  private var assistantDraftIndex: Int = -1
  private var busy: Boolean = false
  private var pendingDraft: String? = null
  private var applyingConfig: Boolean = false
  private val markdownViews = HashMap<Int, AiChatMarkdownView>()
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

  private fun selectedModelId(): String {
    val defaultLabel = AiChatSessionsBundle.message("editor.model.default")
    return selectedModelId(modelComboBox.selectedItem as? String, AiAgentSettings.getInstance(), defaultLabel)
  }

  /** Puts the typed text in the stream, then asks the ADK host for the assistant answer. */
  private fun send() {
    val text = inputArea.text.trim()
    if (text.isEmpty() || busy) {
      return
    }
    messages.add(AiChatMessage.Text(AiChatAuthor.USER, text))
    inputArea.text = ""
    assistantDraftIndex = -1
    pendingDraft = null
    streamRenderAlarm.cancelAllRequests()
    setAssistantDraft("")
    streamScroller.scrollToBottom()
    requestAssistant()
  }

  private fun requestAssistant() {
    val settings = AiAgentSettings.getInstance()
    val defaultLabel = AiChatSessionsBundle.message("editor.model.default")
    val model = selectedModelId(modelComboBox.selectedItem as? String, settings, defaultLabel)
    val apiKey = settings.apiKey
    val modelBaseUrl = settings.baseUrl
    if (apiKey.isEmpty() || model.isEmpty() || modelBaseUrl.isEmpty()) {
      showAssistantError(AiChatSessionsBundle.message("editor.error.missing.settings"))
      return
    }
    busy = true
    val history = historyMessages(messages)
    val conversation = conversationId
    ApplicationManager.getApplication().executeOnPooledThread {
      try {
        val taskId = client.createTask(conversation, model, apiKey, modelBaseUrl, history)
        val chunks = LinkedHashMap<String, StringBuilder>()
        client.pullUntilFinish(taskId) { event ->
          when (event.kind) {
            AiAgentStreamEvent.Kind.MARKDOWN -> {
              if (event.text.isNotEmpty()) {
                val key = event.itemId.ifEmpty { "markdown" }
                chunks.getOrPut(key) { StringBuilder() }.append(event.text)
                val snapshot = chunks.values.joinToString("")
                invokeLater { scheduleAssistantDraft(snapshot) }
              }
            }
            AiAgentStreamEvent.Kind.ERROR -> invokeLater {
              showAssistantError(event.text.ifEmpty { AiChatSessionsBundle.message("editor.error.request.failed") })
            }
            else -> Unit
          }
        }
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
          busy = false
        }
      }
    }
  }

  private fun invokeLater(block: () -> Unit) {
    ApplicationManager.getApplication().invokeLater(block)
  }

  private fun scheduleAssistantDraft(text: String) {
    pendingDraft = text
    if (!streamRenderAlarm.isEmpty) {
      return
    }
    streamRenderAlarm.addRequest({ flushAssistantDraft() }, STREAM_RENDER_DELAY_MS)
  }

  private fun flushAssistantDraft() {
    val text = pendingDraft ?: return
    pendingDraft = null
    streamRenderAlarm.cancelAllRequests()
    setAssistantDraft(text)
  }

  private fun setAssistantDraft(text: String) {
    if (assistantDraftIndex >= 0 && assistantDraftIndex < messages.size) {
      messages[assistantDraftIndex] = AiChatMessage.Text(AiChatAuthor.ASSISTANT, text)
    }
    else {
      messages.add(AiChatMessage.Text(AiChatAuthor.ASSISTANT, text))
      assistantDraftIndex = messages.lastIndex
    }
    render()
  }

  private fun showAssistantError(text: String) {
    setAssistantDraft(text)
  }

  private fun render() {
    val lastIndex = messages.lastIndex
    val last = messages.getOrNull(lastIndex)
    if (last is AiChatMessage.Text && lastIndex == assistantDraftIndex && stream.componentCount == messages.size) {
      markdownViews[lastIndex]?.setMarkdown(last.text)
      streamScroller.requestContentSyncAfterLayout()
      return
    }
    stream.removeAll()
    val live = HashSet<Int>()
    for ((index, message) in messages.withIndex()) {
      stream.add(createCard(message, index, live))
    }
    markdownViews.keys.retainAll(live)
    stream.revalidate()
    stream.repaint()
    streamScroller.requestContentSyncAfterLayout()
  }

  private fun createInputPanel(): JComponent {
    val sendButton = InplaceButton(AiChatSessionsBundle.message("editor.send.tooltip"), AllIcons.Actions.Execute) { send() }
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
    is AiChatMessage.FileChange -> createFileChangeCard(message)
    is AiChatMessage.Command -> createCommandCard(message)
    is AiChatMessage.Tool -> createToolCard(message)
  }

  /** The text of the assistant fills the width of the stream. The text of the user comes in a card. */
  private fun createTextCard(message: AiChatMessage.Text, index: Int, live: MutableSet<Int>): JComponent {
    live.add(index)
    val view = markdownViews.getOrPut(index) {
      AiChatMarkdownView(
        project = project,
        initialText = message.text,
        streaming = index == assistantDraftIndex,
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
    }
    kindLabel.foreground = NamedColorUtil.getInactiveTextColor()
    val heading = JPanel(HorizontalLayout(JBUI.scale(6), SwingConstants.CENTER)).apply {
      isOpaque = false
      add(kindLabel)
      add(JBLabel(message.path).apply { toolTipText = message.path })
      if (message.kind != AiChatFileChangeKind.DELETED) {
        add(createLinesLabel(AiChatSessionsBundle.message("editor.lines.added", message.addedLines), ADDED_LINES_COLOR))
        add(createLinesLabel(AiChatSessionsBundle.message("editor.lines.removed", message.removedLines), REMOVED_LINES_COLOR))
      }
    }
    val body = if (message.detail.isNotEmpty()) createOutputArea(message.detail) else null
    return AiChatCollapsibleCard(
      header = heading,
      body = body,
      expandAccessibleName = AiChatSessionsBundle.message("editor.tool.expand", message.path),
      collapseAccessibleName = AiChatSessionsBundle.message("editor.tool.collapse", message.path),
    ).component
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

  private fun createLinesLabel(text: @Nls String, color: Color): JBLabel = JBLabel(text).apply {
    font = JBFont.small()
    foreground = color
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
