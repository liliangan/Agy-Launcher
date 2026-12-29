package com.github.agylauncher.actions

import com.github.agylauncher.AgyBundle
import com.github.agylauncher.icons.AgyIcons
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.event.ActionEvent
import javax.swing.AbstractAction
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.ScrollPaneConstants

/**
 * Quick Ask 浮窗展示所需的上下文信息。
 */
data class AskAgyContext(
    /** 将附带在提问前的默认文件/行号引用文本（为空表示纯项目提问） */
    val referenceText: String,
    /** 若当前编辑器光标行/选区存在报错诊断，记录含诊断信息的引用供“修复”预设使用 */
    val diagnosticRefText: String? = null
)

/**
 * Quick Ask 快捷提示词预设定义。
 */
private data class AskPreset(
    /** 按钮展示名称 */
    val label: String,
    /** 预设发送指令文案 */
    val prompt: String,
    /** 是否优先附带当前行诊断上下文（如修复场景） */
    val preferDiagnosticContext: Boolean = false
)

/**
 * 编辑器内轻量 Quick Ask 提问浮窗。
 * 展示当前附带的文件/行号引用，支持快捷预设按钮以及 Enter 直接提交、Shift+Enter 换行。
 */
object AskAgyPopup {

    /**
     * 在编辑器光标最佳位置或当前窗口居中展示 Quick Ask 浮窗，并在用户提交时回调最终拼装好的文本。
     */
    fun show(
        project: Project,
        editor: Editor?,
        context: AskAgyContext,
        onSubmit: (String) -> Unit
    ) {
        val textArea = createPromptTextArea()
        var popupRef: JBPopup? = null

        val submitPrompt: (String, Boolean) -> Unit = { promptText, preferDiagnostic ->
            val trimmed = promptText.trim()
            if (trimmed.isNotEmpty()) {
                val payload = buildSubmissionPayload(context, trimmed, preferDiagnostic)
                popupRef?.closeOk(null)
                onSubmit(payload)
            }
        }

        bindEditorKeystrokes(textArea) {
            submitPrompt(textArea.text, false)
        }

        val rootPanel = JPanel(BorderLayout(0, JBUI.scale(8))).apply {
            border = JBUI.Borders.empty(10, 12)
            preferredSize = Dimension(JBUI.scale(500), JBUI.scale(215))
            add(createContextHeader(context), BorderLayout.NORTH)
            add(createPromptScrollPane(textArea), BorderLayout.CENTER)
            add(createFooterPanel(textArea, submitPrompt), BorderLayout.SOUTH)
        }

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(rootPanel, textArea)
            .setTitle(AgyBundle.message("ask.popup.title"))
            .setRequestFocus(true)
            .setFocusable(true)
            .setMovable(true)
            .setResizable(true)
            .setCancelOnClickOutside(true)
            .setCancelKeyEnabled(true)
            .createPopup()

        popupRef = popup
        if (editor != null && !editor.isDisposed) {
            popup.showInBestPositionFor(editor)
        } else {
            popup.showCenteredInCurrentWindow(project)
        }
    }

    /**
     * 创建顶部上下文引用提示条，明确展示本次提问将附带的文件或行号范围；超长时自动截断并在悬停提示中保留全文。
     */
    private fun createContextHeader(context: AskAgyContext): JBLabel {
        val display = if (context.referenceText.isNotEmpty()) {
            val abbreviated = abbreviateContextText(context.referenceText)
            AgyBundle.message("ask.popup.contextAttached", abbreviated)
        } else {
            AgyBundle.message("ask.popup.contextEmpty")
        }
        return JBLabel(display, AgyIcons.Agy, JBLabel.LEFT).apply {
            foreground = JBColor.GRAY
            font = JBUI.Fonts.smallFont()
            toolTipText = context.referenceText.ifEmpty { display }
        }
    }

    /**
     * 对过长的多文件上下文引用做省略截断，避免撑宽 Quick Ask 浮窗。
     */
    private fun abbreviateContextText(text: String): String {
        if (text.length <= MAX_CONTEXT_PREVIEW_CHARS) {
            return text
        }
        return text.take(MAX_CONTEXT_PREVIEW_CHARS - 3) + "..."
    }

    /**
     * 创建支持自动换行与占位提示的多行问题输入框。
     */
    private fun createPromptTextArea(): JBTextArea {
        return JBTextArea(4, 44).apply {
            lineWrap = true
            wrapStyleWord = true
            border = JBUI.Borders.empty(6, 8)
            emptyText.text = AgyBundle.message("ask.popup.placeholder")
        }
    }

    /**
     * 为输入框包裹按需滚动的 ScrollPane。
     */
    private fun createPromptScrollPane(textArea: JBTextArea): JBScrollPane {
        return JBScrollPane(
            textArea,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        ).apply {
            border = JBUI.Borders.customLine(JBColor.border(), 1)
        }
    }

    /**
     * 为输入框绑定 Enter 提交、Shift+Enter 换行的键位映射（兼容中文输入法选词确认）。
     */
    private fun bindEditorKeystrokes(textArea: JBTextArea, onEnterSubmit: () -> Unit) {
        val inputMap = textArea.inputMap
        val actionMap = textArea.actionMap

        inputMap.put(KeyStroke.getKeyStroke("ENTER"), ACTION_SUBMIT)
        actionMap.put(ACTION_SUBMIT, object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent?) {
                onEnterSubmit()
            }
        })

        inputMap.put(KeyStroke.getKeyStroke("shift ENTER"), ACTION_NEWLINE)
        actionMap.put(ACTION_NEWLINE, object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent?) {
                textArea.replaceSelection("\n")
            }
        })
    }

    /**
     * 创建底部快捷预设按钮栏与提交操作区。
     */
    private fun createFooterPanel(
        textArea: JBTextArea,
        onSubmitWithPrompt: (String, Boolean) -> Unit
    ): JPanel {
        val presets = listOf(
            AskPreset(
                label = AgyBundle.message("ask.popup.preset.explain.label"),
                prompt = AgyBundle.message("ask.popup.preset.explain.prompt")
            ),
            AskPreset(
                label = AgyBundle.message("ask.popup.preset.fix.label"),
                prompt = AgyBundle.message("ask.popup.preset.fix.prompt"),
                preferDiagnosticContext = true
            ),
            AskPreset(
                label = AgyBundle.message("ask.popup.preset.review.label"),
                prompt = AgyBundle.message("ask.popup.preset.review.prompt")
            ),
            AskPreset(
                label = AgyBundle.message("ask.popup.preset.tests.label"),
                prompt = AgyBundle.message("ask.popup.preset.tests.prompt")
            )
        )

        val presetRow = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(6), 0)).apply {
            isOpaque = false
            presets.forEach { preset ->
                add(createPresetButton(preset, textArea, onSubmitWithPrompt))
            }
        }

        val hintLabel = JBLabel(AgyBundle.message("ask.popup.hint")).apply {
            foreground = JBColor.GRAY
            font = JBUI.Fonts.smallFont()
        }

        val sendButton = JButton(AgyBundle.message("ask.popup.send")).apply {
            isFocusable = false
            addActionListener {
                onSubmitWithPrompt(textArea.text, false)
            }
        }

        val actionRow = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyTop(6)
            add(hintLabel, BorderLayout.WEST)
            add(sendButton, BorderLayout.EAST)
        }

        return JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = false
            add(presetRow)
            add(actionRow)
        }
    }

    /**
     * 创建单个快捷预设按钮；点击时若输入框已有补充内容则合并提交，否则直接以预设指令提交。
     */
    private fun createPresetButton(
        preset: AskPreset,
        textArea: JBTextArea,
        onSubmitWithPrompt: (String, Boolean) -> Unit
    ): JButton {
        return JButton(preset.label).apply {
            isFocusable = false
            font = JBUI.Fonts.smallFont()
            putClientProperty("JButton.buttonType", "roundRect")
            addActionListener {
                val extra = textArea.text.trim()
                val combined = if (extra.isEmpty()) preset.prompt else "${preset.prompt} $extra"
                onSubmitWithPrompt(combined, preset.preferDiagnosticContext)
            }
        }
    }

    /**
     * 组合最终发往 Antigravity 终端的文本，按单行/多行自动选择空格或换行分隔上下文引用与问题。
     */
    private fun buildSubmissionPayload(
        context: AskAgyContext,
        prompt: String,
        preferDiagnostic: Boolean
    ): String {
        val ref = if (preferDiagnostic && !context.diagnosticRefText.isNullOrEmpty()) {
            context.diagnosticRefText
        } else {
            context.referenceText
        }
        if (ref.isEmpty()) {
            return prompt
        }
        val separator = if (prompt.contains('\n')) "\n" else " "
        return "$ref$separator$prompt"
    }

    private const val ACTION_SUBMIT = "agyQuickAskSubmit"
    private const val ACTION_NEWLINE = "agyQuickAskNewline"

    /** 浮窗顶部上下文提示允许展示的最大字符数 */
    private const val MAX_CONTEXT_PREVIEW_CHARS = 64
}
