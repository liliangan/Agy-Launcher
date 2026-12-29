package com.github.agylauncher.actions

import com.github.agylauncher.AgyBundle
import com.github.agylauncher.settings.AgySettingsState
import com.github.agylauncher.terminal.AgyTerminalService
import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.wm.WindowManager

/**
 * 收集当前文件内全部报错（无错误时回退警告）诊断信息，
 * 按行号格式化为多行引用列表并一次性发送到 Antigravity CLI 终端的动作。
 */
class SendAllFileDiagnosticsToAgyAction : AnAction(), DumbAware {

    /**
     * 指定动作状态更新在后台线程执行。
     */
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    /**
     * 更新动作可见性与可用性，在编辑器或单个文件标签页上下文中显示并启用。
     */
    override fun update(e: AnActionEvent) {
        val project = e.project
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
        val hasDocument = e.getData(CommonDataKeys.EDITOR) != null ||
            (file != null && !file.isDirectory && FileDocumentManager.getInstance().getCachedDocument(file) != null)
        e.presentation.isEnabledAndVisible = project != null && file != null && !file.isDirectory && hasDocument
    }

    /**
     * 读取当前文件的全部错误/警告诊断并发送到终端；若无诊断则给出轻量提示。
     */
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE) ?: return
        val editor = e.getData(CommonDataKeys.EDITOR)
        val document = editor?.document ?: FileDocumentManager.getInstance().getCachedDocument(file) ?: return

        val entries = AgyDiagnosticCollector.collectAllFileDiagnostics(project, document)
        if (entries.isEmpty()) {
            val emptyMessage = AgyBundle.message("action.AgyLauncher.SendAllFileDiagnostics.noDiagnostic")
            if (editor != null) {
                HintManager.getInstance().showInformationHint(editor, emptyMessage)
            } else {
                WindowManager.getInstance().getStatusBar(project)?.info = emptyMessage
            }
            return
        }

        val settings = AgySettingsState.getInstance()
        val formatted = AgyDiagnosticCollector.formatAllFileDiagnostics(project, file, entries, settings)
        val payload = AgyFileRefFormatter.applyTrailingSpace(formatted, settings)

        AgyTerminalService.getInstance(project).sendTextToAgy(payload)
    }
}
