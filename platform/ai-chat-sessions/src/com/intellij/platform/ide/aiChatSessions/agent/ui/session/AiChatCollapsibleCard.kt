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

import com.intellij.icons.AllIcons
import com.intellij.ui.JBColor
import com.intellij.ui.RoundedLineBorder
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import org.jetbrains.annotations.Nls
import java.awt.BorderLayout
import java.awt.Cursor
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.accessibility.AccessibleContext
import javax.accessibility.AccessibleRole
import javax.accessibility.AccessibleState
import javax.accessibility.AccessibleStateSet
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.border.Border

private val CARD_ARC: Int = JBUI.scale(8)

/**
 * One tool-call row. The header stays visible. The body opens when the user activates the header.
 *
 * Pass a null [body] when the row has no extra content. The row then stays closed and has no chevron.
 */
internal class AiChatCollapsibleCard(
  header: JComponent,
  body: JComponent?,
  private val expandAccessibleName: @Nls String,
  private val collapseAccessibleName: @Nls String,
  initiallyOpen: Boolean = false,
) {
  private var open: Boolean = initiallyOpen && body != null
  private val chevron = JBLabel(AllIcons.General.ChevronRight, SwingConstants.CENTER)
  private val bodyHolder = JPanel(BorderLayout()).apply { isOpaque = false }
  private val headerButton = HeaderButton()

  val component: JComponent = JPanel(BorderLayout()).apply {
    isOpaque = false
    border = JBUI.Borders.compound(RoundedLineBorder(JBColor.border(), CARD_ARC), JBUI.Borders.empty())
    add(headerButton, BorderLayout.NORTH)
    add(bodyHolder, BorderLayout.CENTER)
  }

  init {
    if (body != null) {
      bodyHolder.add(body, BorderLayout.CENTER)
    }
    headerButton.layout = BorderLayout()
    headerButton.isOpaque = false
    headerButton.border = headerBorder(focused = false)
    headerButton.add(header, BorderLayout.CENTER)
    if (body != null) {
      headerButton.add(chevron, BorderLayout.EAST)
      headerButton.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
      headerButton.isFocusable = true
      headerButton.addMouseListener(object : MouseAdapter() {
        override fun mouseClicked(e: MouseEvent) {
          if (e.button == MouseEvent.BUTTON1) {
            toggle()
          }
        }
      })
      headerButton.addKeyListener(object : KeyAdapter() {
        override fun keyPressed(e: KeyEvent) {
          if (e.keyCode == KeyEvent.VK_SPACE || e.keyCode == KeyEvent.VK_ENTER) {
            toggle()
            e.consume()
          }
        }
      })
      headerButton.addFocusListener(object : FocusAdapter() {
        override fun focusGained(e: FocusEvent) {
          headerButton.border = headerBorder(focused = true)
        }

        override fun focusLost(e: FocusEvent) {
          headerButton.border = headerBorder(focused = false)
        }
      })
    }
    applyOpenState(notify = false)
  }

  fun setOpen(open: Boolean) {
    if (this.open == open) {
      return
    }
    this.open = open && bodyHolder.componentCount > 0
    applyOpenState(notify = false)
    component.revalidate()
    component.repaint()
  }

  private fun toggle() {
    open = !open
    applyOpenState(notify = true)
    component.revalidate()
    component.repaint()
  }

  private fun applyOpenState(notify: Boolean) {
    bodyHolder.isVisible = open
    chevron.icon = if (open) AllIcons.General.ChevronDown else AllIcons.General.ChevronRight
    headerButton.accessibleContext.accessibleName = if (open) collapseAccessibleName else expandAccessibleName
    if (notify) {
      val context = headerButton.accessibleContext
      val oldState = if (open) AccessibleState.COLLAPSED else AccessibleState.EXPANDED
      val newState = if (open) AccessibleState.EXPANDED else AccessibleState.COLLAPSED
      context.firePropertyChange(AccessibleContext.ACCESSIBLE_STATE_PROPERTY, oldState, newState as Any)
    }
  }

  private fun headerBorder(focused: Boolean): Border {
    val pad = JBUI.Borders.empty(6, 10)
    return if (focused) {
      requireNotNull(JBUI.Borders.compound(JBUI.Borders.customLine(JBUI.CurrentTheme.Focus.focusColor(), 1), pad))
    }
    else {
      pad
    }
  }

  /** The clickable header. The accessible role is a toggle button so a screen reader can announce expand and collapse. */
  private inner class HeaderButton : JPanel() {
    override fun getAccessibleContext(): AccessibleContext {
      if (accessibleContext == null) {
        accessibleContext = object : AccessibleJPanel() {
          override fun getAccessibleRole(): AccessibleRole = AccessibleRole.TOGGLE_BUTTON

          override fun getAccessibleStateSet(): AccessibleStateSet {
            val set = super.getAccessibleStateSet()
            if (isFocusable) {
              set.add(if (open) AccessibleState.EXPANDED else AccessibleState.COLLAPSED)
            }
            return set
          }
        }
      }
      return accessibleContext
    }
  }
}
